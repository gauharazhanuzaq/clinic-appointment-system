package kz.clinic.appointment.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Auto topic creation is OFF in the broker (docs/PLATFORM.md), so the producing service declares its topics.
 * Single broker -> replication factor 1.
 */
@Configuration
public class KafkaTopicConfig {

    public static final String APPOINTMENT_EVENTS = "appointment-events";

    /**
     * Dead-letter topic for the CONSUMER side. Spring Kafka's DeadLetterPublishingRecoverer publishes a failed record
     * to "<topic>.DLT" into the SAME partition number, so this topic must have at least as many partitions as the main one.
     */
    public static final String APPOINTMENT_EVENTS_DLT = APPOINTMENT_EVENTS + ".DLT";

    @Bean
    public NewTopic appointmentEventsTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic appointmentEventsDltTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS_DLT).partitions(3).replicas(1).build();
    }
}
