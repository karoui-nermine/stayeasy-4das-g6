package com.stayeasy.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Correction du texte d'une notification par un administrateur. */
@Data
public class UpdateNotificationRequest {

    @NotBlank(message = "title obligatoire")
    @Size(max = 200, message = "200 caractères au maximum")
    @Schema(example = "Séjour confirmé")
    private String title;

    @NotBlank(message = "message obligatoire")
    @Size(max = 1000, message = "1000 caractères au maximum")
    @Schema(example = "Votre séjour commence le 12/01/2027 à 15:00.")
    private String message;
}
