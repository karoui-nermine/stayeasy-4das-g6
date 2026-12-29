package com.stayeasy.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Vue minimale d'une facture renvoyée par facturation-service. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class InvoiceDto {
    private String invoiceNumber;
    private String status;
    private String gatewayPaymentRef;
    private String gatewayPaymentStatus;
}
