package com.energyshare.transaction_service.security;

import com.energyshare.transaction_service.exception.ApiException;
import java.util.Collection;
import java.util.Map;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

@Component
public class AuthenticatedUserResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return AuthenticatedUser.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)
                || !authentication.isAuthenticated()) {
            throw ApiException.unauthorized("Authentification requise");
        }

        Map<String, Object> claims = jwtAuth.getToken().getClaims();

        // Identifiant utilisateur fourni directement par Keycloak
        String userId = jwtAuth.getToken().getSubject();

        if (userId == null || userId.isBlank()) {
            throw ApiException.forbidden("Identifiant utilisateur Keycloak manquant : sub");
        }

        boolean admin = false;
        Object realmAccess = claims.get("realm_access");

        if (realmAccess instanceof Map<?, ?> access
                && access.get("roles") instanceof Collection<?> roles) {
            admin = roles.contains("ADMIN");
        }

        return new AuthenticatedUser(userId, admin);
    }
}
