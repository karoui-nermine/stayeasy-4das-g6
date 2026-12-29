package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class StayReservationRequest {
    @NotNull(message = "choisissez une chambre")
    private Long roomId;
}
