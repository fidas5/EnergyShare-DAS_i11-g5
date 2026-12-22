package tn.esprit.energyshare.monitoring.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class MonitoringSecurity {
    @Bean
    SecurityFilterChain monitoring(HttpSecurity http,
            @Value("${monitoring.marketplace-key:}") String key) throws Exception {
        JwtAuthenticationConverter jwt = new JwtAuthenticationConverter();
        jwt.setJwtGrantedAuthoritiesConverter(token -> {
            Object realm = token.getClaim("realm_access");
            if (!(realm instanceof Map<?, ?> access) || !(access.get("roles") instanceof List<?> roles)) {
                return List.of();
            }
            return List.of("USER", "ADMIN").stream().filter(roles::contains)
                    .<GrantedAuthority>map(
                            role -> new SimpleGrantedAuthority("ROLE_" + role))
                    .toList();
        });

        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/internal/energy/surplus")
                        .access((authentication, context) -> {
                            String supplied = context.getRequest().getHeader("X-Monitoring-Key");
                            return new AuthorizationDecision(!key.isBlank() && supplied != null
                                    && MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
                                            supplied.getBytes(StandardCharsets.UTF_8)));
                        })
                        .requestMatchers(HttpMethod.DELETE, "/api/readings/**", "/api/energy/readings/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/energy/**", "/api/readings/**").hasAnyRole("USER", "ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.jwt(config -> config.jwtAuthenticationConverter(jwt)))
                .build();
    }
}
