package com.stayeasy.maintenance.dto;

import com.stayeasy.maintenance.enums.MaintenancePriority;
import com.stayeasy.maintenance.enums.MaintenanceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * JSON reçu pour MODIFIER une demande (PUT /api/maintenances/{id}).
 * La chambre et le demandeur ne changent pas : un problème reste lié à sa chambre.
 * Le statut et le technicien ont leurs propres endpoints (/status, /assign, /complete).
 */
@Data
public class MaintenanceUpdateRequest {

    @NotBlank(message = "le titre est obligatoire")
    @Size(max = 150, message = "le titre fait au maximum 150 caractères")
    private String title;

    @Size(max = 1000, message = "la description fait au maximum 1000 caractères")
    private String description;

    @NotNull(message = "le type est obligatoire (PLOMBERIE, ELECTRICITE, CLIMATISATION, CHAUFFAGE, SERRURERIE, AUTRE)")
    private MaintenanceType type;

    /** Optionnel : si absent, la priorité actuelle est conservée. */
    private MaintenancePriority priority;
}
