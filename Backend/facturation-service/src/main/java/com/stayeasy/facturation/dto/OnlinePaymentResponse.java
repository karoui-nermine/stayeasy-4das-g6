package com.stayeasy.facturation.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OnlinePaymentResponse {
    private Long invoiceId;
    private String invoiceNumber;
    private String provider;
    private String paymentId;
    private String checkoutUrl;
    private String currency;
    private BigDecimal amount;
}
