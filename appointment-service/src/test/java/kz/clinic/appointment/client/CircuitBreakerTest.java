package kz.clinic.appointment.client;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.appointment.config.ResilienceConfig;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.ServiceUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class CircuitBreakerTest {

    private static final String TOKEN = "t".repeat(40);

    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger hits = new AtomicInteger();
    private volatile String body = "";

    private IdentityClient identity;
    private ScheduleClient schedule;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();

        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        ClinicProperties props = new ClinicProperties("Asia/Almaty",
                new ClinicProperties.Remote(url), new ClinicProperties.Remote(url), null, null,
                new ClinicProperties.Resilience(50, 4, 4, 1, 1, 30));
        CircuitBreakerRegistry registry = new ResilienceConfig().circuitBreakerRegistry(props, new SimpleMeterRegistry());

        identity = new IdentityClient(props, RestClient.builder(), TOKEN, registry, Clock.systemUTC());
        schedule = new ScheduleClient(props, RestClient.builder(), JsonMapper.builder().build(), TOKEN, registry);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }



    @Test
    void scheduleCircuitOpensAfterRepeatedFailuresAndThenFailsFastWithoutCallingTheService() {
        status.set(500);
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> schedule.availability(1L))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .extracting("code").isEqualTo("SCHEDULE_UNAVAILABLE");
        }
        int callsBefore = hits.get();

        assertThatThrownBy(() -> schedule.availability(1L))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("code").isEqualTo(ScheduleClient.CIRCUIT_OPEN);

        assertThat(hits.get()).as("an open circuit must not send the request").isEqualTo(callsBefore);
    }

    @Test
    void scheduleCircuitClosesAgainAfterTheServiceRecovers() {
        status.set(500);
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> schedule.availability(1L)).isInstanceOf(ServiceUnavailableException.class);
        }
        status.set(200);
        body = "{\"slotId\":1,\"available\":true,\"status\":\"FREE\",\"doctorId\":7}";

        await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(200)).ignoreExceptions().untilAsserted(() -> {
            SlotAvailability slot = schedule.availability(1L);
            assertThat(slot.slotId()).isEqualTo(1L);
            assertThat(slot.available()).isTrue();
        });
    }

    @Test
    void businessAnswersFromScheduleDoNotOpenTheCircuit() {
        status.set(409);
        body = "{\"error\":\"SLOT_ALREADY_RESERVED\",\"message\":\"taken\"}";
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> schedule.reserve(1L, 5L)).isInstanceOf(ConflictException.class);
        }
        assertThat(hits.get()).as("every call reached the service").isEqualTo(10);
    }

    // ---------------------------------------------------------------- Identity: fallback to recently verified accounts

    @Test
    void identityFallbackAcceptsAnAccountVerifiedRecentlyButNotAnUnknownOne() {
        identity.requireDoctor(7L);          // Identity answers 200: 7 is remembered

        status.set(500);                     // Identity goes down
        identity.requireDoctor(7L);          // fallback: accepted

        assertThatThrownBy(() -> identity.requireDoctor(8L))   // never verified: cannot be trusted
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("code").isEqualTo("IDENTITY_UNAVAILABLE");
    }

    @Test
    void identityFallbackAlsoWorksWhileTheCircuitIsOpenWithoutCallingIdentity() {
        identity.requireDoctor(7L);
        status.set(500);
        for (int i = 0; i < 4; i++) {
            identity.requireDoctor(7L);      // each one fails against the server and is saved by the fallback
        }
        int callsBefore = hits.get();

        identity.requireDoctor(7L);          // circuit is open now: answered from the fallback, nothing sent

        assertThat(hits.get()).isEqualTo(callsBefore);
        assertThatThrownBy(() -> identity.requireDoctor(8L))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void anAccountThatIdentitySaysDoesNotExistIsNeverAcceptedByTheFallback() {
        identity.requireDoctor(7L);          // verified once

        status.set(404);                     // later Identity says: no such doctor
        assertThatThrownBy(() -> identity.requireDoctor(7L)).isInstanceOf(BadRequestException.class);

        status.set(500);                     // and now Identity is down
        assertThatThrownBy(() -> identity.requireDoctor(7L)).isInstanceOf(ServiceUnavailableException.class);
    }
}
