package kz.clinic.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties="clinic.security.jwt-secret=test-only-jwt-secret-12345678901234567890")
@AutoConfigureWebTestClient
class ApiGatewayApplicationTest {

    @Autowired
    WebTestClient client;

    @Test
    void protectedIdentityRequiresJwt() {
        client.get().uri("/api/v1/users/7").header("X-User-Id","7").header("X-User-Roles","ADMIN").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/v1/users/7").header("Authorization","Bearer bogus").exchange().expectStatus().isUnauthorized();
    }
    @Test
    void healthIsUp() {
        client.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void internalEndpointsAreNotRouted() {
        client.post().uri("/internal/slots/1/reserve").exchange()
                .expectStatus().isNotFound()
                .expectHeader().exists("X-Correlation-Id");
    }

    @Test
    void keepsClientCorrelationId() {
        client.get().uri("/nothing-here").header("X-Correlation-Id", "abc-123").exchange()
                .expectHeader().valueEquals("X-Correlation-Id", "abc-123");
    }
}
