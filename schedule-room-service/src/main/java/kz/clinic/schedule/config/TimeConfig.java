package kz.clinic.schedule.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TimeConfig {

    /** Injected everywhere instead of calling now() directly, so tests can pin the time. */
    @Bean
    public Clock clock(ClinicProperties props) {
        return Clock.system(ZoneId.of(props.timeZone()));
    }
}
