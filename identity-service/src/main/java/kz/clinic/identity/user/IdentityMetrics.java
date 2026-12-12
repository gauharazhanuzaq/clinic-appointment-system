package kz.clinic.identity.user;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
@Component
public class IdentityMetrics {
    private final MeterRegistry meters;
    public IdentityMetrics(MeterRegistry meters){this.meters=meters;}
    public void login(){meters.counter("clinic.identity.logins.success").increment();}
}
