package com.stayeasy.facturation.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Identité lue dans le jeton du service User, déjà vérifié par Spring Security, jamais dans un en-tête libre.
 * Les règles « ses propres factures » s'appliquent au voyageur ; le propriétaire et l'administrateur gèrent toutes
 * les factures, et les traitements internes (RabbitMQ, contrôle des échéances) n'ont pas d'utilisateur.
 */
@Component
public class JwtIdentityProvider implements IdentityProvider {

    @Override
    public boolean isSecurityEnabled() {
        JwtAuthenticationToken token = currentToken();
        return token != null && !hasRole(token, "PROPRIETAIRE") && !hasRole(token, "ADMIN");
    }

    @Override
    public String getCurrentUserId() {
        JwtAuthenticationToken token = currentToken();
        return token == null ? null : token.getToken().getSubject();
    }

    @Override
    public String getCurrentUserRole() {
        JwtAuthenticationToken token = currentToken();
        if (token == null) return null;
        for (String role : new String[]{"ADMIN", "PROPRIETAIRE", "VOYAGEUR_ETUDIANT"}) {
            if (hasRole(token, role)) return role;
        }
        return null;
    }

    /** E-mail du compte, seulement si le jeton l'indique comme vérifié (le service User ne le fait pas : seul l'identifiant compte). */
    @Override
    public String getVerifiedEmail() {
        JwtAuthenticationToken token = currentToken();
        if (token == null) return null;
        Jwt jwt = token.getToken();
        String email = jwt.getClaimAsString("email");
        return Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")) && email != null && !email.isBlank()
                ? email.trim() : null;
    }

    private static JwtAuthenticationToken currentToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof JwtAuthenticationToken token ? token : null;
    }

    private static boolean hasRole(JwtAuthenticationToken token, String role) {
        return token.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
