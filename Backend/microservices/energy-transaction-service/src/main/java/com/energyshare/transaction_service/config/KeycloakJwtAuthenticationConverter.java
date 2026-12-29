package com.energyshare.transaction_service.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
public class KeycloakJwtAuthenticationConverter
        implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final Set<String> ALLOWED_ROLES =
            Set.of("USER", "ADMIN");

    private final JwtGrantedAuthoritiesConverter defaultConverter =
            new JwtGrantedAuthoritiesConverter();

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {

        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) return Set.of();
        // Keep OAuth2 scopes
        Set<GrantedAuthority> authorities =
                new HashSet<>(defaultConverter.convert(jwt));

        // Extract Keycloak realm_access
        Object realmAccess = jwt.getClaim("realm_access");

        if (!(realmAccess instanceof Map<?, ?> access)) {
            return authorities;
        }

        // Extract realm roles
        Object roles = access.get("roles");

        if (roles instanceof Collection<?> roleList) {

            roleList.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(ALLOWED_ROLES::contains)
                    .map(role -> new SimpleGrantedAuthority(
                            "ROLE_" + role
                    ))
                    .forEach(authorities::add);
        }

        return authorities;
    }
}