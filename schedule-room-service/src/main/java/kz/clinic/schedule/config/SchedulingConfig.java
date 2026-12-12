package kz.clinic.schedule.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Switches the outbox relay on or off together with it ({@code clinic.outbox.enabled}, on by default; off in tests). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "clinic.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
