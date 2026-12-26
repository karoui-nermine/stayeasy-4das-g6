package com.stayeasy.notification.security;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Utilisateur connecté, lu dans le jeton Keycloak transmis par la Gateway.
 * Un même utilisateur peut être désigné dans les événements par son identifiant Keycloak (sub)
 * ou par son nom d'utilisateur : les deux sont acceptés comme identifiants de destinataire.
 */
public record CurrentUser(String subject, String username, List<String> roles) {

    public Set<String> identifiers() {
        Set<String> ids = new LinkedHashSet<>();
        if (subject != null && !subject.isBlank()) ids.add(subject);
        if (username != null && !username.isBlank()) ids.add(username);
        return ids;
    }

    public boolean owns(String recipientId) {
        return recipientId != null && identifiers().contains(recipientId);
    }

    public boolean isAdmin() {
        return roles.contains("ADMIN");
    }
}
