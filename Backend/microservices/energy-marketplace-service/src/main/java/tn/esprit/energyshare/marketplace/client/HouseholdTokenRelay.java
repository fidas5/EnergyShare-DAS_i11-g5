package tn.esprit.energyshare.marketplace.client;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

// Registered only for HouseholdClient, never for other Feign destinations.
class HouseholdTokenRelay {
    @Bean
    RequestInterceptor householdAuthorization() {
        return request -> {
            if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth) {
                request.header("Authorization", "Bearer " + auth.getToken().getTokenValue());
            }
        };
    }
}
