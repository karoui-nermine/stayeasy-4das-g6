package com.stayeasy.facturation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class InvoiceCreateRequest {

    private Long reservationId;

    @NotBlank(message = "userId est obligatoire")
    private String userId;

    private String ownerId;

    @NotBlank(message = "customerName est obligatoire")
    private String customerName;

    @Email(message = "Format d'adresse email invalide")
    private String customerEmail;

    private String currency = "TND";

    private LocalDateTime dueDate;

    private LocalDateTime expiresAt;

    @DecimalMin(value = "0.00", message = "La remise fixe ne peut pas être négative")
    private BigDecimal discountAmount;

    @DecimalMin(value = "0.00", message = "Le pourcentage de remise doit être >= 0")
    @DecimalMax(value = "100.00", message = "Le pourcentage de remise doit être <= 100")
    private BigDecimal discountPercent;

    @Valid
    private List<InvoiceLineRequest> lines = new ArrayList<>();
}
