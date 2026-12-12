
package kz.clinic.identity.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import kz.clinic.common.security.JwtTokens;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(IdentityProperties.class)
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(IdentityProperties props) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(props.corsOrigin()));
        config.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id"));
        config.setExposedHeaders(List.of("Location", "X-Correlation-Id"));

        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    SecurityFilterChain identitySecurity(
            HttpSecurity http,
            JwtService jwt,
            IdentityProperties props
    ) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(c -> {})
                .sessionManagement(s ->
                        s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                kz.clinic.common.security.SecurityResponses.write(
                                        req, res, 401, "AUTHENTICATION_REQUIRED"))
                        .accessDeniedHandler((req, res, ex) ->
                                kz.clinic.common.security.SecurityResponses.write(
                                        req, res, 403, "ACCESS_DENIED")))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/login",
                                "/api/auth/register/patient",
                                "/api/auth/register/doctor",
                                "/api/patients/register",
                                "/api/doctors/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/register/patient",
                                "/api/v1/auth/register/doctor",
                                "/api/v1/patients/register",
                                "/api/v1/doctors/register"
                        ).permitAll()
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/v3/api-docs"
                        ).permitAll()
                        .requestMatchers("/internal/**").hasRole("SERVICE")
                        .requestMatchers("/api/**").hasAnyRole("PATIENT", "DOCTOR", "ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(
                            HttpServletRequest req,
                            HttpServletResponse res,
                            FilterChain chain
                    ) throws ServletException, IOException {
                        String header = req.getHeader("Authorization");

                        if (header != null) {
                            try {
                                if (req.getRequestURI()
                                        .substring(req.getContextPath().length())
                                        .startsWith("/internal/")
                                        && JwtTokens.internalMatches(header, props.internalToken())) {

                                    SecurityContextHolder.getContext().setAuthentication(
                                            new UsernamePasswordAuthenticationToken(
                                                    "service",
                                                    null,
                                                    List.of(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                            )
                                    );
                                } else {
                                    if (!header.startsWith("Bearer ")) {
                                        throw new IllegalArgumentException("Invalid bearer");
                                    }

                                    var actor = jwt.verify(header.substring(7));

                                    SecurityContextHolder.getContext().setAuthentication(
                                            new UsernamePasswordAuthenticationToken(
                                                    actor.id().toString(),
                                                    null,
                                                    actor.roles().stream()
                                                            .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                                                            .toList()
                                            )
                                    );
                                }
                            } catch (JwtException | IllegalArgumentException ex) {
                                kz.clinic.common.security.SecurityResponses.write(
                                        req, res, 401, "INVALID_TOKEN");
                                return;
                            }
                        }

                        chain.doFilter(req, res);
                    }
                }, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
