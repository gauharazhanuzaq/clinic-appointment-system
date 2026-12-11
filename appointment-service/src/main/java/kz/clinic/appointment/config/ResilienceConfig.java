package kz.clinic.appointment.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.common.error.ServiceUnavailableException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ResilienceConfig {

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry(ClinicProperties props, MeterRegistry meters) {
        ClinicProperties.Resilience r = props.resilience();
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .failureRateThreshold(r.failureRateThreshold())
                .minimumNumberOfCalls(r.minimumCalls())
                .slidingWindowSize(r.slidingWindowSize())
                .waitDurationInOpenState(Duration.ofSeconds(r.waitInOpenSeconds()))
                .permittedNumberOfCallsInHalfOpenState(r.halfOpenCalls())
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordException(e -> e instanceof ServiceUnavailableException)
                .build();
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(config);
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(meters);
        return registry;
    }
}
