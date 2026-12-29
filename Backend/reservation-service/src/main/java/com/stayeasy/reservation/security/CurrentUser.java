package com.stayeasy.reservation.security;

import com.stayeasy.reservation.exception.ForbiddenException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Personne connectée, lue dans le jeton Keycloak déjà vérifié, jamais dans un paramètre ou un en-tête libre. */
@Component
public class CurrentUser {

    public String id() {
        return token().getToken().getSubject();
    }

    public boolean isAdmin() {
        return hasRole("ADMIN");
    }

    public boolean isOwner() {
        return hasRole("PROPRIETAIRE");
    }

    /** Jeton à transmettre aux autres services pour agir au nom de la même personne. */
    public static String bearer() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof JwtAuthenticationToken t ? "Bearer " + t.getToken().getTokenValue() : null;
    }

    private static boolean hasRole(String role) {
        return token().getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    private static JwtAuthenticationToken token() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) return token;
        throw new ForbiddenException("Utilisateur non identifié");
    }
}
