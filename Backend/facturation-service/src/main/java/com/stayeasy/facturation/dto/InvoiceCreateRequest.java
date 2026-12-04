package com.stayeasy.facturation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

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

    private String currency = "TND";

    private LocalDateTime expiresAt;

    @Valid
    private List<InvoiceLineRequest> lines = new ArrayList<>();
}
