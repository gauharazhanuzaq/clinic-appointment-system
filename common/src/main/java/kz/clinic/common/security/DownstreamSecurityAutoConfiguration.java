package kz.clinic.common.security;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
@AutoConfiguration
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name="clinic.security.downstream-enabled",havingValue="true")
public class DownstreamSecurityAutoConfiguration {
    @Bean DownstreamSecurityFilter downstreamSecurityFilter(@Value("${JWT_SECRET}") String key,@Value("${INTERNAL_API_TOKEN}") String internal){return new DownstreamSecurityFilter(key,internal);}
}
