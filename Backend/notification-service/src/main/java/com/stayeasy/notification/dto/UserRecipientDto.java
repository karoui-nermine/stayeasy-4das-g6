package com.stayeasy.notification.dto;

import lombok.Data;

import java.util.Map;

/** Représentation d'un destinataire renvoyée par le microservice User (MS7). */
@Data
public class UserRecipientDto {
    private Long id;
    private String keycloakId;
    private String nom;
    private String prenom;
    private String email;
    private String telephone;
    private String role;
    private String statut;
    private Boolean emailEnabled;
    private Boolean inAppEnabled;
    private String preferredChannel;
    private Map<String, Object> profilVoyageur;
    private Map<String, Object> profilProprietaire;

    public String resolvePreferredChannel() {
        if (preferredChannel != null && !preferredChannel.isBlank()) {
            return preferredChannel.toUpperCase();
        }
        if (profilVoyageur != null && profilVoyageur.get("preferredChannel") != null) {
            return String.valueOf(profilVoyageur.get("preferredChannel")).toUpperCase();
        }
        if (Boolean.FALSE.equals(emailEnabled) && !Boolean.FALSE.equals(inAppEnabled)) {
            return "IN_APP";
        }
        return (email != null && !email.isBlank()) ? "EMAIL" : "IN_APP";
    }

    public String resolveDisplayName() {
        String full = ((prenom != null ? prenom : "") + " " + (nom != null ? nom : "")).trim();
        if (!full.isEmpty()) return full;
        return (email != null && !email.isBlank()) ? email : "client";
    }
}
