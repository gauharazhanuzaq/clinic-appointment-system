package kz.clinic.appointment;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared Testcontainers declarations for PostgreSQL and Kafka integration tests.
 * Spring Boot's @ImportTestcontainers manages their lifecycle with the test ApplicationContext.
 */
public abstract class PostgresKafkaIntegrationTest {

    public static class Containers {
        public static final PostgreSQLContainer POSTGRES =
                new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                        .withDatabaseName("clinic_test")
                        .withUsername("clinic")
                        .withPassword("clinic");

        public static final KafkaContainer KAFKA =
                new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));

        @DynamicPropertySource
        static void registerContainerProperties(DynamicPropertyRegistry registry) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
            registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        }
    }
}
