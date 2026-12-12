package kz.clinic.schedule;

import com.jayway.jsonpath.JsonPath;
import kz.clinic.schedule.event.OutboxEvent;
import kz.clinic.schedule.event.OutboxRepository;
import kz.clinic.schedule.event.OutboxStatus;
import kz.clinic.schedule.slot.TimeSlotRepository;
import kz.clinic.schedule.slot.SlotStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end API test on H2 (PostgreSQL mode) with the real Flyway migrations. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduleRoomApiTest {

    /** "Now" for every test: 2030-01-09 12:00 Almaty. Schedules are created for 2030-01-10. */
    static final Instant NOW = Instant.parse("2030-01-09T07:00:00Z");
    static final String DAY = "2030-01-10";

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(NOW, ZoneId.of("Asia/Almaty"));
        }
    }

    @Autowired
    MockMvc mvc;
    private String auth(){return "Bearer "+new kz.clinic.common.security.JwtTokens("test-only-jwt-secret-12345678901234567890").issue(1,"admin@example.org","ADMIN",60);}
    private static final String INTERNAL="Bearer test-only-internal-token-12345678901234567890";
    @Autowired
    TimeSlotRepository slotRepo;
    @Autowired
    OutboxRepository outbox;

    static final AtomicInteger seq = new AtomicInteger();
    long roomId;
    long doctorId;

    @BeforeEach
    void setUp() throws Exception {
        int n = seq.incrementAndGet();
        doctorId = 1000 + n;
        String body = """
                {"code":"R-%d","name":"Room %d","floor":2}""".formatted(n, n);
        roomId = id(postJson("/api/rooms", body).andExpect(status().isCreated()));
    }

    @Test
    void fullBookingLifecycle() throws Exception {
        long scheduleId = id(createSchedule(doctorId, roomId, "09:00", "11:00", 30)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalSlots").value(4)));

        String slots = mvc.perform(get("/api/slots").header("Authorization",auth()).param("doctorId", "" + doctorId).param("from", DAY)
                        .param("status", "AVAILABLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andReturn().getResponse().getContentAsString();
        long slotId = ((Number) JsonPath.read(slots, "$[0].id")).longValue();

        mvc.perform(get("/api/slots/{id}/availability", slotId).header("Authorization",auth()))
                .andExpect(jsonPath("$.available").value(true));

        // reserve, then retry with the same appointment -> still 200 (idempotent)
        reserve(slotId, 501).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESERVED"));
        reserve(slotId, 501).andExpect(status().isOk());
        // another appointment -> 409
        reserve(slotId, 502).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("SLOT_ALREADY_RESERVED"));
        // same appointment cannot hold two slots
        long secondSlot = ((Number) JsonPath.read(slots, "$[1].id")).longValue();
        reserve(secondSlot, 501).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("APPOINTMENT_ALREADY_HAS_SLOT"));

        mvc.perform(get("/api/slots/{id}/availability", slotId).header("Authorization",auth()))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value("RESERVED"));

        // schedule with a reservation cannot be deleted
        mvc.perform(delete("/api/schedules/{id}", scheduleId).header("Authorization",auth())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("SCHEDULE_HAS_RESERVATIONS"));
        // room with upcoming schedule cannot be deactivated
        mvc.perform(delete("/api/rooms/{id}", roomId).header("Authorization",auth())).andExpect(status().isConflict());

        // release by a stranger -> 409; by owner -> 200; again -> 200 (idempotent compensation)
        release(slotId, 999).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("SLOT_RESERVED_BY_OTHER"));
        release(slotId, 501).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("AVAILABLE"));
        release(slotId, 501).andExpect(status().isOk());

        mvc.perform(delete("/api/schedules/{id}", scheduleId).header("Authorization",auth())).andExpect(status().isNoContent());
        mvc.perform(get("/api/slots/{id}", slotId).header("Authorization",auth())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("SLOT_NOT_FOUND"));
        mvc.perform(delete("/api/rooms/{id}", roomId).header("Authorization",auth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void rejectsOverlappingSchedules() throws Exception {
        createSchedule(doctorId, roomId, "09:00", "12:00", 20).andExpect(status().isCreated());

        // same doctor, other room, overlapping time
        long otherRoom = id(postJson("/api/rooms", """
                {"code":"X-%d","name":"Other"}""".formatted(doctorId)));
        createSchedule(doctorId, otherRoom, "11:00", "13:00", 20).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOCTOR_SCHEDULE_OVERLAP"));
        // other doctor, same room, overlapping time
        createSchedule(doctorId + 500, roomId, "11:59", "13:00", 20).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ROOM_SCHEDULE_OVERLAP"));
        // back-to-back is fine
        createSchedule(doctorId + 500, roomId, "12:00", "13:00", 20).andExpect(status().isCreated());
    }

    @Test
    void validatesInput() throws Exception {
        createSchedule(doctorId, roomId, "12:00", "09:00", 30).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_TIME_RANGE"));
        createSchedule(doctorId, roomId, "09:00", "12:00", 1).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("slotDurationMinutes"));
        postJson("/api/schedules", """
                {"doctorId":1,"roomId":%d,"workDate":"2030-01-08","startTime":"09:00","endTime":"10:00","slotDurationMinutes":30}"""
                .formatted(roomId)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DATE_IN_PAST"));
        createSchedule(doctorId, 999_999, "09:00", "10:00", 30).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("ROOM_NOT_FOUND"));
        postJson("/api/rooms", "{\"code\":\"R-" + (doctorId - 1000) + "\",\"name\":\"dup\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("ROOM_CODE_TAKEN"));
        postJson("/api/rooms", "{not json").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("MALFORMED_REQUEST"));
    }

    @Test
    void concurrentReservationsGiveTheSlotToExactlyOneAppointment() throws Exception {
        createSchedule(doctorId, roomId, "15:00", "15:30", 30).andExpect(status().isCreated());
        long slotId = slotRepo.search(doctorId, null, null,
                java.time.LocalDate.parse(DAY).atStartOfDay(), java.time.LocalDate.parse(DAY).plusDays(1).atStartOfDay())
                .getFirst().getId();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            long appointmentId = 7000 + i + doctorId * 100;
            calls.add(() -> reserve(slotId, appointmentId).andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : pool.invokeAll(calls)) {
            statuses.add(f.get());
        }
        pool.shutdown();

        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(threads - 1);
        assertThat(slotRepo.findById(slotId).orElseThrow().getStatus()).isEqualTo(SlotStatus.RESERVED);
    }

    @Test
    void unknownPathReturnsUnifiedErrorBody() throws Exception {
        mvc.perform(get("/api/nope").header("Authorization",auth())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // --- withdraw: the schedule disappears and a ScheduleCancelled event is queued for Kafka ---

    @Test
    void withdrawDeletesTheScheduleAndQueuesOneEventListingTheBookedSlots() throws Exception {
        long scheduleId = id(createSchedule(doctorId, roomId, "09:00", "11:00", 30).andExpect(status().isCreated()));
        String slots = mvc.perform(get("/api/slots").header("Authorization", auth())
                        .param("doctorId", "" + doctorId).param("from", DAY).param("status", "AVAILABLE"))
                .andReturn().getResponse().getContentAsString();
        long bookedSlot = ((Number) JsonPath.read(slots, "$[0].id")).longValue();
        long freeSlot = ((Number) JsonPath.read(slots, "$[1].id")).longValue();
        reserve(bookedSlot, 601).andExpect(status().isOk());

        postJson("/api/schedules/" + scheduleId + "/withdraw", "{\"reason\":\"Doctor is ill\"}")
                .andDo(org.springframework.test.web.servlet.result.MockMvcResultHandlers.print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(scheduleId))
                .andExpect(jsonPath("$.affectedAppointments").value(1));

        // schedule and slots are gone
        mvc.perform(get("/api/schedules/{id}", scheduleId).header("Authorization", auth())).andExpect(status().isNotFound());
        mvc.perform(get("/api/slots/{id}", bookedSlot).header("Authorization", auth())).andExpect(status().isNotFound());
        mvc.perform(get("/api/slots/{id}", freeSlot).header("Authorization", auth())).andExpect(status().isNotFound());

        // exactly one event, keyed by the schedule, with the booked slot and its appointment
        java.util.List<OutboxEvent> events = outbox.findByAggregateIdOrderByIdAsc(scheduleId);
        assertThat(events).hasSize(1);
        OutboxEvent event = events.get(0);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getEventType()).isEqualTo("ScheduleCancelled");
        String payload = event.getPayload();
        assertThat((String) JsonPath.read(payload, "$.reason")).isEqualTo("Doctor is ill");
        assertThat(((Number) JsonPath.read(payload, "$.doctorId")).longValue()).isEqualTo(doctorId);
        assertThat((String) JsonPath.read(payload, "$.workDate")).isEqualTo(DAY);
        assertThat((java.util.List<?>) JsonPath.read(payload, "$.reservations")).hasSize(1);
        assertThat(((Number) JsonPath.read(payload, "$.reservations[0].slotId")).longValue()).isEqualTo(bookedSlot);
        assertThat(((Number) JsonPath.read(payload, "$.reservations[0].appointmentId")).longValue()).isEqualTo(601L);
    }

    @Test
    void withdrawOfAScheduleWithoutBookingsStillPublishesAnEventWithNoReservations() throws Exception {
        long scheduleId = id(createSchedule(doctorId, roomId, "09:00", "10:00", 30).andExpect(status().isCreated()));

        postJson("/api/schedules/" + scheduleId + "/withdraw", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedAppointments").value(0));

        OutboxEvent event = outbox.findByAggregateIdOrderByIdAsc(scheduleId).get(0);
        assertThat((java.util.List<?>) JsonPath.read(event.getPayload(), "$.reservations")).isEmpty();
    }

    @Test
    void withdrawOfAnUnknownScheduleIs404AndWritesNoEvent() throws Exception {
        long before = outbox.count();
        postJson("/api/schedules/999999/withdraw", "{}").andExpect(status().isNotFound());
        assertThat(outbox.count()).isEqualTo(before);
    }

    @Test
    void anotherDoctorCannotWithdrawThisSchedule() throws Exception {
        long scheduleId = id(createSchedule(doctorId, roomId, "09:00", "10:00", 30).andExpect(status().isCreated()));
        String otherDoctor = "Bearer " + new kz.clinic.common.security.JwtTokens("test-only-jwt-secret-12345678901234567890")
                .issue(doctorId + 1, "other@example.org", "DOCTOR", 60);

        mvc.perform(post("/api/schedules/{id}/withdraw", scheduleId).header("Authorization", otherDoctor)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        assertThat(outbox.findByAggregateIdOrderByIdAsc(scheduleId)).isEmpty();
        mvc.perform(get("/api/schedules/{id}", scheduleId).header("Authorization", auth())).andExpect(status().isOk());
    }

    // --- helpers ---

    // ---------------------------------------------------------------- /api/v1 and security

    @Test
    void versionedPathsWorkAndCreatedResourcesHaveALocation() throws Exception {
        String room = mvc.perform(post("/api/v1/rooms").header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"V1-%d\",\"name\":\"Versioned\",\"floor\":1}".formatted(seq.incrementAndGet())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long newRoomId = ((Number) JsonPath.read(room, "$.id")).longValue();

        mvc.perform(post("/api/v1/rooms").header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"V1-%d\",\"name\":\"Versioned\",\"floor\":1}".formatted(seq.incrementAndGet())))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", org.hamcrest.Matchers.startsWith("/api/v1/rooms/")));

        mvc.perform(get("/api/v1/rooms").header("Authorization", auth())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/slots").header("Authorization", auth()).param("doctorId", "" + doctorId))
                .andExpect(status().isOk());
        assertThat(newRoomId).isPositive();
    }

    @Test
    void versionedPathsAreProtectedLikeTheOldOnes() throws Exception {
        String patient = "Bearer " + new kz.clinic.common.security.JwtTokens("test-only-jwt-secret-12345678901234567890")
                .issue(7, "patient@example.org", "PATIENT", 60);

        mvc.perform(get("/api/v1/rooms")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rooms")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/rooms").header("Authorization", patient)).andExpect(status().isForbidden());
        mvc.perform(get("/api/rooms").header("Authorization", patient)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/schedules").header("Authorization", patient)).andExpect(status().isForbidden());
        // /internal is reachable only with the internal token, never with a user token
        mvc.perform(get("/internal/slots/1/availability").header("Authorization", auth()))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions createSchedule(long doctor, long room, String from, String to, int duration) throws Exception {
        return postJson("/api/schedules", """
                {"doctorId":%d,"roomId":%d,"workDate":"%s","startTime":"%s","endTime":"%s","slotDurationMinutes":%d}"""
                .formatted(doctor, room, DAY, from, to, duration));
    }

    private ResultActions reserve(long slotId, long appointmentId) throws Exception {
        return postJson("/internal/slots/" + slotId + "/reserve", "{\"appointmentId\":" + appointmentId + "}");
    }

    private ResultActions release(long slotId, long appointmentId) throws Exception {
        return postJson("/internal/slots/" + slotId + "/release", "{\"appointmentId\":" + appointmentId + "}");
    }

    private ResultActions postJson(String url, String body) throws Exception {
        return mvc.perform(post(url).header("Authorization",url.startsWith("/internal/")?INTERNAL:auth()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
}
