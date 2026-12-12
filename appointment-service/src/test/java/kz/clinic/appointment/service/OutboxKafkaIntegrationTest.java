package kz.clinic.appointment.service;

import kz.clinic.appointment.PostgresKafkaIntegrationTest;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.event.OutboxEvent;
import kz.clinic.appointment.event.OutboxRelay;
import kz.clinic.appointment.event.OutboxRepository;
import kz.clinic.appointment.event.OutboxService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Properties;

import static kz.clinic.appointment.TestData.DOCTOR;
import static kz.clinic.appointment.TestData.PATIENT;
import static kz.clinic.appointment.TestData.inDays;
import static kz.clinic.appointment.TestData.now;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ImportTestcontainers(PostgresKafkaIntegrationTest.Containers.class)
@ActiveProfiles("test")
class OutboxKafkaIntegrationTest extends PostgresKafkaIntegrationTest {

    @Autowired OutboxRelay relay;
    @Autowired OutboxService outboxService;
    @Autowired OutboxRepository outbox;
    @Autowired AppointmentRepository appointments;
    @Autowired TransactionTemplate tx;
    @Autowired KafkaTemplate<String, String> kafka;

    @Test
    void publishesOutboxEventToRealKafkaBroker() {
        outbox.deleteAll();
        appointments.deleteAll();

        Appointment appointment = appointments.save(
                Appointment.reserving(PATIENT, DOCTOR, 901L, inDays(3), now()));
        OutboxEvent event = tx.execute(status ->
                outboxService.enqueue(appointment, "AppointmentCreated", null, null));

        assertThat(event).isNotNull();
        assertThat(relay.relayOnce()).isBetween(0, 1);
        assertThat(outbox.findById(event.getId()).orElseThrow().getStatus().name()).isEqualTo("SENT");

        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, PostgresKafkaIntegrationTest.Containers.KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "appointment-outbox-test-" + System.nanoTime());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

        try (Consumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of("appointment-events"));
            var records = consumer.poll(Duration.ofSeconds(10));
            assertThat(records).anySatisfy(record -> {
                assertThat(record.key()).isEqualTo(String.valueOf(appointment.getId()));
                assertThat(record.value()).isEqualTo(event.getPayload());
            });
        }
    }
}
