package com.stayeasy.facturation.client;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;

/** Retrouve l'adresse email d'un client dans user-service, sans jamais bloquer la facturation. */
@Service
public class CustomerDirectory {

    private static final Logger log = LoggerFactory.getLogger(CustomerDirectory.class);

    private final UserClient userClient;

    public CustomerDirectory(UserClient userClient) {
        this.userClient = userClient;
    }

    /** Retourne l'email du profil, ou null si le profil est absent ou user-service indisponible. */
    public String findEmail(String userId) {
        if (userId == null || !userId.matches("\\d{1,9}")) return null; // identifiants numériques du service User
        try {
            Map<String, Object> user = userClient.findById(Long.valueOf(userId));
            Object email = user != null ? user.get("email") : null;
            return email != null && !String.valueOf(email).isBlank() ? String.valueOf(email).trim() : null;
        } catch (FeignException.NotFound e) {
            log.info("Aucun profil utilisateur pour {} : facture créée sans email", userId);
        } catch (Exception e) {
            log.warn("user-service indisponible, facture créée sans email : {}", e.getMessage());
        }
        return null;
    }
}
