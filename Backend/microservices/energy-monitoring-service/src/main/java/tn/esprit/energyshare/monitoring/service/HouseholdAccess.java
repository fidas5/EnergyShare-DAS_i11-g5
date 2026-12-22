package tn.esprit.energyshare.monitoring.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class HouseholdAccess {
    public boolean isAdmin() {
        return current().getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    public String household() {
        Object value = current().getToken().getClaim("household_id");
        if (value instanceof String id && !id.isBlank()) return id.trim();
        if (value instanceof Number id) return id.toString();
        throw new AccessDeniedException("No household assigned");
    }

    public void check(String id) {
        if (!isAdmin() && !household().equals(id.trim())) {
            throw new AccessDeniedException("Household access denied");
        }
    }

    private JwtAuthenticationToken current() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                && token.isAuthenticated()) return token;
        throw new AccessDeniedException("A verified identity is required");
    }
}
