package kz.clinic.appointment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Switches all {@code @Scheduled} jobs on or off ({@code clinic.jobs.enabled}, on by default; off in tests). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "clinic.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
