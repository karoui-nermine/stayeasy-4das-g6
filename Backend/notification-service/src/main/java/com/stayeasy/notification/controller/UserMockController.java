package com.stayeasy.notification.controller;

import com.stayeasy.notification.dto.UserRecipientDto;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Mock temporaire de MS7 (User) pour les tests locaux et la démo lorsque user-service n'est pas démarré.
 * Couvre à la fois la route de la slide 13 (/api/user/{id}) et les routes de user-service (/mock/api/users/...).
 */
@Hidden
@RestController
@ConditionalOnProperty(name = "notification.user-mock.enabled", havingValue = "true", matchIfMissing = true)
public class UserMockController {

    @GetMapping({"/api/user/{id}", "/mock/api/users/{id}/profil"})
    public UserRecipientDto mockById(@PathVariable Long id) {
        return buildMock(String.valueOf(id), id);
    }

    @GetMapping("/mock/api/users/keycloak/{keycloakId}")
    public UserRecipientDto mockByKeycloak(@PathVariable String keycloakId) {
        return buildMock(keycloakId, 1L);
    }

    public static UserRecipientDto buildMock(String identifier, Long numericId) {
        UserRecipientDto dto = new UserRecipientDto();
        dto.setId(numericId);
        dto.setKeycloakId(identifier);
        dto.setPrenom("Karim");
        dto.setNom("Ben Ali");
        dto.setEmail("user-" + identifier + "@stayeasy.local");
        dto.setRole("VOYAGEUR_ETUDIANT");
        dto.setStatut("ACTIF");
        dto.setEmailEnabled(true);
        dto.setInAppEnabled(true);
        dto.setPreferredChannel("EMAIL");
        dto.setProfilVoyageur(Map.of("preferences", "NATURE,CALME", "preferredChannel", "EMAIL"));
        return dto;
    }
}
