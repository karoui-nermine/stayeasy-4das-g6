package com.stayeasy.facturation.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CancelInvoiceRequest {

    @NotBlank(message = "Le motif d'annulation est obligatoire")
    private String reason;
}
