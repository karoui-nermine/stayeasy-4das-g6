package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Champs d'une facture utiles aux statistiques, sans charger les lignes. */
public record InvoiceFacts(Long id, String invoiceNumber, Long reservationId, String userId, String ownerId,
                           String customerName, String customerEmail, InvoiceStatus status,
                           BigDecimal totalAmount, LocalDateTime createdAt) {
}
