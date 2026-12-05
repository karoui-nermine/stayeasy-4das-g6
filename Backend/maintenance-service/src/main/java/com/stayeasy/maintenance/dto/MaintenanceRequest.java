package com.stayeasy.maintenance.dto;

import com.stayeasy.maintenance.enums.MaintenancePriority;
import com.stayeasy.maintenance.enums.MaintenanceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** JSON reçu pour CRÉER une demande (POST /api/maintenances). */
@Data
public class MaintenanceRequest {

    @NotBlank(message = "le titre est obligatoire")
    @Size(max = 150, message = "le titre fait au maximum 150 caractères")
    private String title;

    @Size(max = 1000, message = "la description fait au maximum 1000 caractères")
    private String description;

    @NotNull(message = "le type est obligatoire (PLOMBERIE, ELECTRICITE, CLIMATISATION, CHAUFFAGE, SERRURERIE, AUTRE)")
    private MaintenanceType type;

    /** Optionnel : MEDIUM par défaut. */
    private MaintenancePriority priority;

    @NotNull(message = "la chambre (roomId) est obligatoire")
    @Positive(message = "roomId doit être un nombre positif")
    private Long roomId;

    @NotBlank(message = "l'identifiant du demandeur (reporterId) est obligatoire")
    private String reporterId;
}
