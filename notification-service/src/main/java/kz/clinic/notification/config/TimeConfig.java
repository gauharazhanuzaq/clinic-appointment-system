package kz.clinic.notification.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TimeConfig {

    /** Injected instead of calling now() directly so tests can pin the time. Clinic-local zone (docs/event-contracts.md). */
    @Bean
    public Clock clock(@Value("${clinic.time-zone:Asia/Almaty}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
