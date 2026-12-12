package kz.clinic.schedule.config;

import kz.clinic.common.event.EventTypes;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * The broker has auto topic creation off (docs/PLATFORM.md), so the producing service declares its topic.
 * Appointment Service (the consumer) declares the same topics with the same settings, so either can start first.
 * Single broker -> replication factor 1.
 */
@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic scheduleEventsTopic() {
        return TopicBuilder.name(EventTypes.SCHEDULE_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }
}
