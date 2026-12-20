package com.stayeasy.colocation.service;

import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
public class CurrentUserService {
    public String id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt && authentication.isAuthenticated()) {
            return jwt.getToken().getSubject();
        }
        throw new UnauthorizedException("Une identité Keycloak vérifiée est requise");
    }

    public boolean hasRole(String role) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }

    public void requireAnyRole(String... roles) {
        for (String role : roles) if (hasRole(role)) return;
        throw new ForbiddenException("Votre rôle ne permet pas cette action");
    }
}
