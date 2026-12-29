package com.stayeasy.facturation.payment;

import org.springframework.beans.factory.annotation.Value;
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
    private final String demoUrl;

    public MockPaymentGateway(@Value("${app.payment.demo-url:http://localhost:3000/paiement-demo}") String demoUrl) {
        this.demoUrl = demoUrl;
    }

    @Override
    public CreatePaymentResult createPayment(String invoiceNumber, BigDecimal amount, String currency, String description) {
        String id = "tr_mock_" + UUID.randomUUID().toString().substring(0, 8);
        String checkoutUrl = demoUrl + "?paiement=" + id;
        store.put(id, new PaymentDetails(id, "open", currency, amount.setScale(2, RoundingMode.HALF_UP), invoiceNumber));
        return new CreatePaymentResult(id, checkoutUrl);
    }

    @Override
    public PaymentDetails getPayment(String paymentId) {
        PaymentDetails details = store.get(paymentId);
        // Les paiements simulés sont en mémoire : après un redémarrage, l'ancien est considéré comme expiré
        return details != null ? details : new PaymentDetails(paymentId, "expired", null, null, null);
    }

    /** Choix fait sur la page de démonstration : paid ou canceled. Un paiement terminé ne change plus. */
    public void finish(String paymentId, String status) {
        store.computeIfPresent(paymentId, (id, d) -> "open".equals(d.status())
                ? new PaymentDetails(id, status, d.currency(), d.amount(), d.invoiceNumber()) : d);
    }
}
