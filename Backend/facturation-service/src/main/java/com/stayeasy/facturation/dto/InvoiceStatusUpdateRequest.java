package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.InvoiceStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class InvoiceStatusUpdateRequest {

    @NotNull(message = "Le statut est obligatoire (ISSUED, PAID, CANCELLED)")
    private InvoiceStatus status;

    private String paymentRef;
}
