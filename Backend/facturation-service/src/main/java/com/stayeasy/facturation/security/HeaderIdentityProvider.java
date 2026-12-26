package com.stayeasy.facturation.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Ancienne implémentation (X-User-Id, X-User-Role), conservée mais non utilisée : ces en-têtes sont falsifiables.
 * Voir {@link JwtIdentityProvider}.
 */
public class HeaderIdentityProvider implements IdentityProvider {

    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USER_ROLE = "X-User-Role";

    private final boolean securityEnabled;

    public HeaderIdentityProvider(@Value("${app.security.enabled:false}") boolean securityEnabled) {
        this.securityEnabled = securityEnabled;
    }

    @Override
    public boolean isSecurityEnabled() {
        return securityEnabled;
    }

    @Override
    public String getCurrentUserId() {
        HttpServletRequest req = currentRequest();
        return req != null ? req.getHeader(HEADER_USER_ID) : null;
    }

    @Override
    public String getCurrentUserRole() {
        HttpServletRequest req = currentRequest();
        return req != null ? req.getHeader(HEADER_USER_ROLE) : null;
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }
}
