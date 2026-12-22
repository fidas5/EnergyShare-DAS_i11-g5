package tn.esprit.energyshare.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakJwtAuthenticationConverterTest {

    private final KeycloakJwtAuthenticationConverter converter =
            new KeycloakJwtAuthenticationConverter();

    @Test
    void shouldExtractUserRole() {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject("fida-id")
                .claim("preferred_username", "fida")
                .claim("scope", "openid profile email")
                .claim("realm_access", Map.of(
                        "roles", List.of(
                                "USER",
                                "offline_access",
                                "uma_authorization"
                        )
                ))
                .build();

        var authorities = converter.convert(jwt);

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder(
                        "ROLE_USER",
                        "SCOPE_openid",
                        "SCOPE_profile",
                        "SCOPE_email"
                );
    }

    @Test
    void shouldExtractAdminAndUserRoles() {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject("admin-id")
                .claim("realm_access", Map.of(
                        "roles", List.of("USER", "ADMIN")
                ))
                .build();

        var authorities = converter.convert(jwt);

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder(
                        "ROLE_USER",
                        "ROLE_ADMIN"
                );
    }

    @Test
    void shouldNotGrantRolesWhenRealmAccessIsMissing() {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject("unknown-user")
                .build();

        var authorities = converter.convert(jwt);

        assertThat(authorities).isEmpty();
    }
}