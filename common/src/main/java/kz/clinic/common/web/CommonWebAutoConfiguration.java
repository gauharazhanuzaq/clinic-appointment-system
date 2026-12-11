package kz.clinic.common.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;

/** Plugs shared web components into any servlet-based service. Not active in the reactive gateway. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import(GlobalExceptionHandler.class)
public class CommonWebAutoConfiguration {
    @org.springframework.context.annotation.Bean CorrelationLoggingFilter correlationLoggingFilter(){return new CorrelationLoggingFilter();}
}
