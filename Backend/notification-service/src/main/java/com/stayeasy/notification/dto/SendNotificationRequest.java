package com.stayeasy.notification.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Requête d'envoi synchrone d'une notification via OpenFeign (Scénario 1). */
@Data
public class SendNotificationRequest {

    @NotBlank(message = "recipientId (ou userId) obligatoire")
    @JsonAlias("userId")
    @Schema(description = "Numéro du compte destinataire", example = "1")
    private String recipientId;

    @Size(max = 40, message = "40 caractères au maximum")
    @Schema(example = "SYSTEM")
    private String type = "SYSTEM";

    @NotBlank(message = "title obligatoire")
    @Size(max = 200, message = "200 caractères au maximum")
    @Schema(example = "Information")
    private String title;

    @NotBlank(message = "message obligatoire")
    @Size(max = 700, message = "700 caractères au maximum")
    @Schema(example = "votre séjour est confirmé.")
    private String message;

    @Schema(description = "Vide : canal préféré du destinataire", example = "EMAIL")
    private String channel;

    @Schema(description = "Facultatif : le même eventId n'est traité qu'une fois", example = "evt-demo-1")
    private String eventId;
}
