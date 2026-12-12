package kz.clinic.schedule.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Title and the Bearer (JWT) scheme, so that the Authorize button of the gateway's Swagger UI works. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI scheduleOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Schedule & Room Service").version("v1")
                        .description("Rooms, doctor schedules and bookable time slots. "
                                + "Also reachable under the old paths /api/rooms, /api/schedules, /api/slots."))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
