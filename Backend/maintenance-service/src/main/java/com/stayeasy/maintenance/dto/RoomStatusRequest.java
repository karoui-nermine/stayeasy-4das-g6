package com.stayeasy.maintenance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Corps envoyé à Accommodation pour changer le statut d'une chambre : { "status": "EN_MAINTENANCE" } */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoomStatusRequest {
    private String status;
}
