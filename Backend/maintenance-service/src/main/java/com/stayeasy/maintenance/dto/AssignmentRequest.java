package com.stayeasy.maintenance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** JSON reçu pour affecter un technicien : { "technicianId": "tech-01" } */
@Data
public class AssignmentRequest {

    @NotBlank(message = "l'identifiant du technicien (technicianId) est obligatoire")
    private String technicianId;
}
