package com.stayeasy.notification.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Requête d'envoi synchrone d'une notification via OpenFeign (Scénario 1). */
@Data
public class SendNotificationRequest {

    @NotBlank(message = "recipientId (ou userId) obligatoire")
    @JsonAlias("userId")
    private String recipientId;

    private String type = "SYSTEM";

    @NotBlank(message = "title obligatoire")
    private String title;

    @NotBlank(message = "message obligatoire")
    private String message;

    private String channel;

    private String eventId;
}
