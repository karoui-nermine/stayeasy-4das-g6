package com.stayeasy.accommodation.security;

import com.stayeasy.accommodation.entity.Accommodation;
import com.stayeasy.accommodation.exception.ForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Personne connectée, lue dans le jeton Keycloak déjà vérifié, jamais dans un paramètre ou un champ du formulaire. */
@Component
public class CurrentUser {

    private static final String INTERNAL_HEADER = "X-Internal-Service-Token";

    private final HttpServletRequest request;
    private final String internalToken;

    public CurrentUser(HttpServletRequest request, @Value("${internal.api-token:}") String internalToken) {
        this.request = request;
        this.internalToken = internalToken;
    }

    public String id() {
        return token().getToken().getSubject();
    }

    public boolean isAdmin() {
        return token().getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }

    /** Seul le propriétaire du logement, ou l'administrateur, modifie ce logement et ses chambres. */
    public void checkCanManage(Accommodation accommodation) {
        if (!isAdmin() && !id().equals(accommodation.getOwnerId())) {
            throw new ForbiddenException("Accès refusé : ce logement appartient à un autre propriétaire");
        }
    }

    /**
     * Appel d'un autre microservice (la maintenance change le statut d'une chambre) : jeton interne et aucun jeton
     * d'utilisateur. Un appel venu de la Gateway porte toujours un jeton d'utilisateur, il n'est donc jamais interne.
     */
    public boolean isInternalService() {
        String received = request.getHeader(INTERNAL_HEADER);
        return !internalToken.isBlank() && received != null && request.getHeader("Authorization") == null
                && MessageDigest.isEqual(received.getBytes(StandardCharsets.UTF_8), internalToken.getBytes(StandardCharsets.UTF_8));
    }

    private static JwtAuthenticationToken token() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) return token;
        throw new ForbiddenException("Utilisateur non identifié");
    }
}
