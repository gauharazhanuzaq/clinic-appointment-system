
package kz.clinic.notification.config;

import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.service.InvalidEventException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConsumerConfig {

    public static final String APPOINTMENT_EVENTS_DLT =
            EventTypes.APPOINTMENT_EVENTS_TOPIC + ".DLT";

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<Object, Object> template,
            NotificationMetrics metrics,
            NotificationProperties props) {

        DeadLetterPublishingRecoverer dlt =
                new DeadLetterPublishingRecoverer(
                        template,
                        (record, exception) ->
                                new TopicPartition(
                                        APPOINTMENT_EVENTS_DLT,
                                        record.partition()
                                )
                );

        dlt.setFailIfSendResultIsError(true);

        ConsumerRecordRecoverer recoverer = (record, exception) -> {
            metrics.incrementDeadLettered();
            dlt.accept(record, exception);
        };

        DefaultErrorHandler handler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(
                        props.kafka().backoffMs(),
                        props.kafka().maxRetries()
                )
        );

        handler.addNotRetryableExceptions(InvalidEventException.class);

        return handler;
    }

    @Bean
    public NewTopic appointmentEventsDltTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS_DLT)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
