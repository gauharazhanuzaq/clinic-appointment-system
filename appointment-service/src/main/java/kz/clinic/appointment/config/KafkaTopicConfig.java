package kz.clinic.appointment.config;

import kz.clinic.common.event.EventTypes;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String APPOINTMENT_EVENTS = "appointment-events";

    public static final String APPOINTMENT_EVENTS_DLT = APPOINTMENT_EVENTS + ".DLT";

    @Bean
    public NewTopic appointmentEventsTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic appointmentEventsDltTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS_DLT).partitions(3).replicas(1).build();
    }
    public static final String SCHEDULE_EVENTS = EventTypes.SCHEDULE_EVENTS_TOPIC;
    public static final String SCHEDULE_EVENTS_DLT = SCHEDULE_EVENTS + ".DLT";

    @Bean
    public NewTopic scheduleEventsTopic() {
        return TopicBuilder.name(SCHEDULE_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic scheduleEventsDltTopic() {
        return TopicBuilder.name(SCHEDULE_EVENTS_DLT).partitions(3).replicas(1).build();
    }
}
