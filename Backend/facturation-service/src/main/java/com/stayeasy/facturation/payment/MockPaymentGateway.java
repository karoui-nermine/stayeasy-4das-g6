package com.stayeasy.facturation.payment;

import com.stayeasy.facturation.exception.ResourceNotFoundException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Implémentation simulée de PaymentGateway lorsque PAYMENT_MOCK=true. */
@Component
@ConditionalOnProperty(name = "app.payment.mock", havingValue = "true", matchIfMissing = true)
public class MockPaymentGateway implements PaymentGateway {

    private final Map<String, PaymentDetails> store = new ConcurrentHashMap<>();

    @Override
    public CreatePaymentResult createPayment(String invoiceNumber, BigDecimal amount, String currency, String description) {
        String id = "tr_mock_" + UUID.randomUUID().toString().substring(0, 8);
        String checkoutUrl = "http://localhost:3000/#mock-mollie-" + id;
        store.put(id, new PaymentDetails(id, "paid", currency, amount.setScale(2, RoundingMode.HALF_UP), invoiceNumber));
        return new CreatePaymentResult(id, checkoutUrl);
    }

    @Override
    public PaymentDetails getPayment(String paymentId) {
        PaymentDetails details = store.get(paymentId);
        if (details == null) {
            throw new ResourceNotFoundException("Paiement simulé introuvable : " + paymentId);
        }
        return details;
    }
}
