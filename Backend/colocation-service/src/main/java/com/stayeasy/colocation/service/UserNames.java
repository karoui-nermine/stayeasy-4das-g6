package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.UserProfileClient;
import com.stayeasy.colocation.dto.UserProfileDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Noms des voyageurs, lus dans user-service. Sans réponse, l'action continue sans le nom. */
@Component
public class UserNames {
    private final UserProfileClient client;
    private final String internalApiToken;

    public UserNames(UserProfileClient client,
                     @Value("${INTERNAL_API_TOKEN:stayeasy-internal-development-token-change-me}") String internalApiToken) {
        this.client = client;
        this.internalApiToken = internalApiToken;
    }

    public UserProfileDto find(String userId) {
        if (userId == null || userId.isBlank()) return null;
        try { return client.getUser(userId, internalApiToken); }
        catch (Exception ignored) { return null; }
    }

    /** « Prénom Nom », ou null si le nom est inconnu : un identifiant n'est jamais affiché à sa place. */
    public String displayName(UserProfileDto profile) {
        if (profile == null) return null;
        String name = ((profile.getPrenom() == null ? "" : profile.getPrenom().trim()) + " "
                + (profile.getNom() == null ? "" : profile.getNom().trim())).trim();
        return name.isBlank() ? null : name;
    }

    public String displayName(String userId) { return displayName(find(userId)); }
}
