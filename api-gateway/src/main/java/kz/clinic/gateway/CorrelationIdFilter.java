package kz.clinic.gateway;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * 1. Strips identity headers sent by clients, so nobody can fake X-User-Id / X-User-Roles.
 *    Мирас's JWT filter runs after this one and sets them from the validated token.
 * 2. Ensures every request has X-Correlation-Id and echoes it in the response.
 * A WebFilter (not a route GlobalFilter) so it also runs for unmatched paths, e.g. 404s.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {

    static final String CORRELATION_ID = "X-Correlation-Id";
    static final String USER_ID = "X-User-Id";
    static final String USER_ROLES = "X-User-Roles";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(CORRELATION_ID);
        String correlationId = (incoming == null || incoming.isBlank() || incoming.length() > 64)
                ? UUID.randomUUID().toString() : incoming;

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(h -> {
                    h.remove(USER_ID);
                    h.remove(USER_ROLES);
                    h.set(CORRELATION_ID, correlationId);
                })
                .build();
        exchange.getResponse().getHeaders().set(CORRELATION_ID, correlationId);
        return chain.filter(exchange.mutate().request(request).build());
    }
}
