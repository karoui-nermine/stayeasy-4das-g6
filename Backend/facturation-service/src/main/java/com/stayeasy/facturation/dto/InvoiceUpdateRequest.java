package com.stayeasy.facturation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class InvoiceUpdateRequest {

    private String ownerId;

    private String customerName;

    private String currency;

    private LocalDateTime dueDate;

    private LocalDateTime expiresAt;

    @DecimalMin(value = "0.00", message = "La remise fixe ne peut pas être négative")
    private BigDecimal discountAmount;

    @DecimalMin(value = "0.00", message = "Le pourcentage de remise doit être >= 0")
    @DecimalMax(value = "100.00", message = "Le pourcentage de remise doit être <= 100")
    private BigDecimal discountPercent;

    @Valid
    private List<InvoiceLineRequest> lines;
}
