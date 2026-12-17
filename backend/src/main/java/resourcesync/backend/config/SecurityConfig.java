
package resourcesync.backend.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(
                List.of("http://localhost:5173")
        );

        configuration.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "PATCH",
                        "DELETE",
                        "OPTIONS"
                )
        );

        configuration.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type",
                        "Accept",
                        "Origin",
                        "X-Requested-With"
                )
        );

        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {

        JwtGrantedAuthoritiesConverter authoritiesConverter =
                new JwtGrantedAuthoritiesConverter();

        authoritiesConverter.setAuthoritiesClaimName("role");
        authoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(
                authoritiesConverter
        );

        return converter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {

        http
            .cors(cors -> cors
                    .configurationSource(corsConfigurationSource())
            )

            .csrf(csrf -> csrf.disable())

            .sessionManagement(session -> session
                    .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            .formLogin(form -> form.disable())

            .httpBasic(basic -> basic.disable())

            .authorizeHttpRequests(auth -> auth

                    .requestMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()

                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/login"
                    ).permitAll()

                    .requestMatchers(
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html"
                    ).permitAll()

                    .requestMatchers(
                            HttpMethod.GET,
                            "/actuator/health"
                    ).permitAll()

                    // CSV import permissions.
                    // Analysts can upload, validate and import CSV files.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/import-batches/upload",
                            "/api/import-batches/*/validate",
                            "/api/import-batches/*/import"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR",
                            "DATA_ANALYST"
                    )

                    // Shortage alert viewing and action permissions.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/shortage-alerts/*/view"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/shortage-alerts/*/action",
                            "/api/shortage-alerts/*/resolve"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    // User management is exclusively for ADMIN.
                    .requestMatchers("/api/admin/**")
                    .hasRole("ADMIN")

                    // All authenticated roles can read API data.
                    .requestMatchers(HttpMethod.GET, "/api/**")
                    .hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR",
                            "DATA_ANALYST"
                    )

                    // Other POST operations are restricted.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/**"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/**"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/**"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    .requestMatchers(
                            HttpMethod.DELETE,
                            "/api/**"
                    ).hasAnyRole(
                            "ADMIN",
                            "HOSPITAL_ADMINISTRATOR"
                    )

                    .anyRequest().authenticated()
            )

            .oauth2ResourceServer(oauth2 -> oauth2
                    .jwt(jwt -> jwt
                            .jwtAuthenticationConverter(
                                    jwtAuthenticationConverter
                            )
                    )
            );

        return http.build();
    }
}
