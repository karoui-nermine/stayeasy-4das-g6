package com.stayeasy.maintenance.dto;

import com.stayeasy.maintenance.enums.MaintenanceStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** JSON reçu pour changer le statut : { "status": "IN_PROGRESS" } */
@Data
public class StatusRequest {

    @NotNull(message = "le statut est obligatoire (PENDING, IN_PROGRESS, COMPLETED, CANCELLED)")
    private MaintenanceStatus status;
}
