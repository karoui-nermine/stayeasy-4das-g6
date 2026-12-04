package com.stayeasy.facturation.dto;

import jakarta.validation.Valid;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class InvoiceUpdateRequest {

    private String ownerId;

    private String customerName;

    private String currency;

    private LocalDateTime expiresAt;

    @Valid
    private List<InvoiceLineRequest> lines;
}
