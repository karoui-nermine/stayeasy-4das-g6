package com.stayeasy.facturation.payment;

import java.math.BigDecimal;

/** Abstraction du prestataire de paiement en ligne (Mollie ou Mock). */
public interface PaymentGateway {

    record CreatePaymentResult(String paymentId, String checkoutUrl) {
    }

    record PaymentDetails(String paymentId, String status, String currency, BigDecimal amount, String invoiceNumber) {
    }

    CreatePaymentResult createPayment(String invoiceNumber, BigDecimal amount, String currency, String description);

    PaymentDetails getPayment(String paymentId);

    /** Annule un paiement non terminé. Faux si le prestataire ne le permet pas. */
    default boolean cancelPayment(String paymentId) {
        return false;
    }
}
