package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.InvoiceStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class InvoiceResponse {
    private Long id;
    private Long version;
    private String invoiceNumber;
    private String idempotencyKey;
    private Long reservationId;
    private String userId;
    private String ownerId;
    private String customerName;
    private String customerEmail;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private String promoCode;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private String currency;
    private String paymentUrl;
    private String paymentRef;
    private String paymentProvider;
    private String gatewayPaymentRef;
    private String gatewayPaymentStatus;
    private String paymentLink;
    private LocalDateTime paymentAttemptedAt;
    private InvoiceStatus status;
    private LocalDateTime dueDate;
    private LocalDateTime expiresAt;
    private LocalDateTime paidAt;
    private LocalDateTime cancelledAt;
    private String cancelReason;
    private boolean refundRequired;
    private LocalDateTime sentAt;
    private LocalDateTime cancellationMailSentAt;
    private int cancellationMailAttempts;
    private LocalDateTime createdAt;
    private List<InvoiceLineResponse> lines = new ArrayList<>();
}
