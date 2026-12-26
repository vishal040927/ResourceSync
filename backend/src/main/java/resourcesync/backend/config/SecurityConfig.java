package resourcesync.backend.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] ALL_ROLES = {
            "ADMIN",
            "MANAGER",
            "ANALYST"
    };

    private static final String[] MANAGER_AND_ADMIN = {
            "ADMIN",
            "MANAGER"
    };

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

                    // CORS preflight.
                    .requestMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()

                    // Public authentication and health endpoints.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/login"
                    ).permitAll()

                    .requestMatchers(
                            HttpMethod.GET,
                            "/api/health",
                            "/actuator/health"
                    ).permitAll()

                    .requestMatchers(
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html"
                    ).permitAll()

                    // ADMIN-only user management.
                    .requestMatchers("/api/admin/**")
                    .hasRole("ADMIN")


                    // CSV upload, validation and import:
                    // all three roles can perform these operations.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/import-batches/upload",
                            "/api/import-batches/*/validate",
                            "/api/import-batches/*/import"
                    ).hasAnyRole(ALL_ROLES)

                    // Data-quality assessment is available to all roles.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/data-quality/assess/**",
                            "/api/data-quality/assess-all"
                    ).hasAnyRole(ALL_ROLES)

                    // All roles can generate shortage-risk assessments.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/shortage-risk/assess-all"
                    ).hasAnyRole(ALL_ROLES)

                    // All roles can prepare advisory recommendations.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/interventions/recommendations"
                    ).hasAnyRole(ALL_ROLES)

                    // Direct unverified overwrite of live status is deprecated and denied.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/resource-status"
                    ).denyAll()

                    // All roles can submit genuine daily observations (always PENDING).
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/resource-snapshots/manual",
                            "/api/oxygen-observations",
                            "/api/medicine-observations"
                    ).hasAnyRole(ALL_ROLES)

                    // Legacy snapshot creation is not permitted.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/resource-snapshots/resource/**"
                    ).denyAll()

                    // Manual human observation verification endpoints are retired;
                    // valid observations are accepted automatically by backend validation.
                    .requestMatchers(
                            HttpMethod.GET,
                            "/api/snapshot-verification/**",
                            "/api/observation-verification/**"
                    ).denyAll()
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/snapshot-verification/**",
                            "/api/observation-verification/**"
                    ).denyAll()

                    // Resource profiles and capacity attestation: ADMIN only.
                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/resources/*/profile/**"
                    ).hasRole("ADMIN")
                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/resources/*/profile/capacity-attestation"
                    ).hasRole("ADMIN")

                    // Research mapping governance: propose/approve/reject/revoke ADMIN; clinical attestation ADMIN/MANAGER.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/research-mappings/*/attest"
                    ).hasAnyRole(MANAGER_AND_ADMIN)
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/research-mappings",
                            "/api/research-mappings/*/approve",
                            "/api/research-mappings/*/reject",
                            "/api/research-mappings/*/revoke"
                    ).hasRole("ADMIN")

                    // Anyone can mark an alert as viewed.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/shortage-alerts/*/view"
                    ).hasAnyRole(ALL_ROLES)

                    // Phase 8 deterministic intelligence & decision-support permissions.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/intelligence/dependencies"
                    ).hasRole("ADMIN")
                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/intelligence/dependencies/*/active"
                    ).hasRole("ADMIN")
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/intelligence/dependencies/*/verify"
                    ).hasAnyRole(MANAGER_AND_ADMIN)
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/intelligence/recovery-simulations",
                            "/api/intelligence/recovery-simulations/compare",
                            "/api/intelligence/redistributions/propose",
                            "/api/intelligence/recommendations/generate"
                    ).hasAnyRole(ALL_ROLES)
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/intelligence/redistributions/*/approve",
                            "/api/intelligence/redistributions/*/reject"
                    ).hasRole("ADMIN")
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/intelligence/recommendations/*/approve",
                            "/api/intelligence/recommendations/*/reject",
                            "/api/intelligence/recommendations/*/dismiss"
                    ).hasAnyRole(MANAGER_AND_ADMIN)

                    // Only managers and admins can record, resolve, or evaluate operational alerts and demo evaluations.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/shortage-alerts/*/action",
                            "/api/shortage-alerts/*/resolve",
                            "/api/shortage-alerts/evaluate-operational",
                            "/api/intelligence/demonstration/evaluations/*/review"
                    ).hasAnyRole(MANAGER_AND_ADMIN)

                    // ResourceSync permanently supports only Beds, Oxygen, and Medicines;
                    // category creation/modification is disabled.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/resource-categories",
                            "/api/resource-categories/**"
                    ).denyAll()
                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/resource-categories/**"
                    ).denyAll()
                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/resource-categories/**"
                    ).denyAll()

                    // Hospital and department configuration:
                    // ADMIN only until limited manager endpoints exist.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/hospitals",
                            "/api/hospitals/*/departments"
                    ).hasRole("ADMIN")

                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/hospitals/**",
                            "/api/departments/**",
                            "/api/resources/**"
                    ).hasRole("ADMIN")

                    // Managers may update only resource safety thresholds and category-wide thresholds.
                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/resources/*/safety-threshold"
                    ).hasAnyRole(MANAGER_AND_ADMIN)
                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/category-thresholds/*"
                    ).hasAnyRole(MANAGER_AND_ADMIN)
                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/hospitals/**",
                            "/api/departments/**",
                            "/api/resources/**"
                    ).hasRole("ADMIN")

                    // Resource creation is ADMIN only.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/resources"
                    ).hasRole("ADMIN")

                    // Prediction is available to all roles.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/ml-integration/forecast/predict",
                            "/api/ml-integration/forecast/predict/**",
                            "/api/ml-integration/dataset/features"
                    ).hasAnyRole(ALL_ROLES)

                    // Training and evaluation are unavailable through
                    // the operational hospital application.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/ml-integration/forecast/train",
                            "/api/ml-integration/forecast/evaluate"
                    ).denyAll()

                    // All roles can read hospital operational data,
                    // forecasts, alerts, assessments and model information.
                    .requestMatchers(
                            HttpMethod.GET,
                            "/api/**"
                    ).hasAnyRole(ALL_ROLES)

                    // Deny every other API write unless explicitly allowed.
                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/**"
                    ).denyAll()

                    .requestMatchers(
                            HttpMethod.PUT,
                            "/api/**"
                    ).denyAll()

                    .requestMatchers(
                            HttpMethod.PATCH,
                            "/api/**"
                    ).denyAll()

                    .requestMatchers(
                            HttpMethod.DELETE,
                            "/api/**"
                    ).denyAll()

                    // Other non-API routes require authentication.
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