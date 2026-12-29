package tn.esprit.energyshare.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.reactive.CorsConfigurationSource;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            KeycloakJwtAuthenticationConverter keycloakConverter,
            CorsConfigurationSource corsConfigurationSource)  {

        JwtAuthenticationConverter jwtConverter =
                new JwtAuthenticationConverter();

        jwtConverter.setJwtGrantedAuthoritiesConverter(
                keycloakConverter
        );

        ReactiveJwtAuthenticationConverterAdapter reactiveConverter =
                new ReactiveJwtAuthenticationConverterAdapter(
                        jwtConverter
                );

        return http
                .cors(cors -> cors.configurationSource(
                        corsConfigurationSource
                ))

                .csrf(csrf -> csrf.disable())

                .authorizeExchange(exchange -> exchange

                        // ==========================================
                        // 1. PUBLIC ENDPOINTS
                        // ==========================================

                        .pathMatchers("/actuator/health")
                        .permitAll()

                        .pathMatchers(HttpMethod.GET, "/ready").permitAll()

                        // ==========================================
                        // 2. SWAGGER - LOCAL DEVELOPMENT
                        // ==========================================

                        .pathMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/webjars/**",
                                "/v3/api-docs/**",
                                "/monitoring/v3/api-docs",
                                "/marketplace/v3/api-docs",
                                "/transaction/v3/api-docs",
                                "/user-household/v3/api-docs"   // AJOUT : Swagger User & Household
                        ).permitAll()

                        // ==========================================
                        // 3. ADMIN - TECHNICAL ENDPOINTS
                        // ==========================================

                        .pathMatchers(
                                "/actuator/**",
                                "/rag/health",
                                "/rag/health/db",
                                "/rag/health/ready",
                                "/api/offers/instance",
                                "/api/users/instance-info"
                        ).hasRole("ADMIN")

                        // ==========================================
                        // 4. ADMIN - BUSINESS OPERATIONS
                        // ==========================================

                        .pathMatchers(
                                HttpMethod.PATCH,
                                "/api/reservations/*/expire"
                        ).hasRole("ADMIN")

                        .pathMatchers(
                                HttpMethod.DELETE,
                                "/api/readings/**",
                                "/api/energy/readings/**"
                        ).hasRole("ADMIN")

                        // ==========================================
                        // 5. USER & HOUSEHOLD SERVICE
                        .pathMatchers(HttpMethod.POST, "/api/users").hasAnyRole("USER", "ADMIN")
                        // ==========================================

                        .pathMatchers(
                                "/api/users/me",
                                "/api/users/me/**",
                                "/api/households/me",
                                "/api/households/me/**"
                        ).hasAnyRole("USER", "ADMIN")

                        .pathMatchers(
                                "/api/users/**",
                                "/api/households/**",
                                "/api/solar-installations/**"   // AJOUT : installations solaires
                        ).hasRole("ADMIN")

                        // ==========================================
                        // 6. ENERGY MARKETPLACE SERVICE
                        // ==========================================

                        .pathMatchers(
                                "/api/offers/**",
                                "/api/requests/**",
                                "/api/reservations/**",
                                "/api/matching/**"
                        ).hasAnyRole("USER", "ADMIN")

                        // ==========================================
                        // 7. ENERGY MONITORING SERVICE
                        // ==========================================

                        .pathMatchers(
                                "/api/readings/**",
                                "/api/balances/**",
                                "/api/alerts/**",
                                "/api/statistics/**",
                                "/api/energy/**"
                        ).hasAnyRole("USER", "ADMIN")

                        // ==========================================
                        // 8. ENERGY TRANSACTION SERVICE
                        // ==========================================

                        .pathMatchers("/api/transactions/**")
                        .hasAnyRole("USER", "ADMIN")

                        // ==========================================
                        // 9. RAG ASSISTANT SERVICE
                        // ==========================================

                        .pathMatchers("/api/ai/**")
                        .hasAnyRole("USER", "ADMIN")

                        // ==========================================
                        // 10. DENY UNDEFINED ENDPOINTS
                        // ==========================================

                        .anyExchange().denyAll()
                )

                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt ->
                                jwt.jwtAuthenticationConverter(
                                        reactiveConverter
                                )
                        )
                )

                .build();
    }
}
