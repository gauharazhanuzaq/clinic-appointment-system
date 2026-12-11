package kz.clinic.appointment.client;

import kz.clinic.common.web.Headers;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Builds the {@link RestClient} used for service-to-service calls to {@code /internal/**} endpoints.
 *
 * <ul>
 *   <li>Every request carries {@code Authorization: Bearer <INTERNAL_API_TOKEN>}. Identity and Schedule reject
 *       {@code /internal/**} calls without it (401), so without this header every booking would fail.</li>
 *   <li>The correlation id of the incoming request (MDC key {@code correlationId}, set by
 *       {@code CorrelationLoggingFilter}) is forwarded, so one booking can be followed through the logs of all services.</li>
 * </ul>
 */
final class InternalRestClients {

    private static final String MDC_CORRELATION_ID = "correlationId";

    private InternalRestClients() {
    }

    static RestClient create(RestClient.Builder builder, String baseUrl, String internalToken) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new IllegalStateException("INTERNAL_API_TOKEN is not set: calls to /internal/** would be rejected");
        }
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(2));
        rf.setReadTimeout(Duration.ofSeconds(3));
        return builder
                .baseUrl(baseUrl)
                .requestFactory(rf)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + internalToken)
                .requestInterceptor(forwardCorrelationId())
                .build();
    }

    private static ClientHttpRequestInterceptor forwardCorrelationId() {
        return (request, body, execution) -> {
            String id = MDC.get(MDC_CORRELATION_ID);
            if (id != null) {
                request.getHeaders().set(Headers.CORRELATION_ID, id);
            }
            return execution.execute(request, body);
        };
    }
}
