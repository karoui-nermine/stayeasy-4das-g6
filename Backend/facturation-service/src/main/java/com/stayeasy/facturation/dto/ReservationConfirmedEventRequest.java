package com.stayeasy.facturation.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ReservationConfirmedEventRequest {

    @NotNull(message = "reservationId est obligatoire")
    private Long reservationId;

    @NotBlank(message = "userId est obligatoire")
    private String userId;

    @NotNull(message = "totalPrice est obligatoire")
    @DecimalMin(value = "0.01", message = "totalPrice doit être strictement positif")
    private BigDecimal totalPrice;

    @NotNull(message = "roomId est obligatoire")
    private Long roomId;

    @NotNull(message = "startDate est obligatoire")
    private LocalDate startDate;

    @NotNull(message = "endDate est obligatoire")
    private LocalDate endDate;

    private String customerName;
    @Email(message = "Format d'adresse email invalide")
    private String customerEmail;
    private String ownerId;
}
