package com.stayeasy.notification.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Lit l'utilisateur connecté dans l'en-tête Authorization.
 * La signature du jeton est déjà vérifiée par l'API Gateway (resource server OAuth2) :
 * ce service ne fait que décoder la partie « payload » pour connaître le destinataire.
 * Sans jeton (appel direct sur le port 8086, Postman, tests), aucun filtre n'est appliqué.
 */
@Component
public class CurrentUserResolver {

    private final HttpServletRequest request;
    private final ObjectMapper objectMapper;

    public CurrentUserResolver(HttpServletRequest request, ObjectMapper objectMapper) {
        this.request = request;
        this.objectMapper = objectMapper;
    }

    public Optional<CurrentUser> current() {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return Optional.empty();
        String[] parts = header.substring(7).trim().split("\\.");
        if (parts.length < 2) return Optional.empty();
        try {
            byte[] json = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode claims = objectMapper.readTree(new String(json, StandardCharsets.UTF_8));
            List<String> roles = new ArrayList<>();
            claims.path("resource_access").path("apiGateway").path("roles").forEach(r -> roles.add(r.asText()));
            return Optional.of(new CurrentUser(
                    claims.path("sub").asText(null),
                    claims.path("preferred_username").asText(null),
                    roles));
        } catch (IllegalArgumentException | java.io.IOException e) {
            return Optional.empty();
        }
    }
}
