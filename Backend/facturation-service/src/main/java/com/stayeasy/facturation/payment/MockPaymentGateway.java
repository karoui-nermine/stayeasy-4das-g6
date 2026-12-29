package com.stayeasy.facturation.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Implémentation simulée de PaymentGateway quand aucune clé Mollie n'est configurée (voir PaymentMode). */
@Component
@Conditional(PaymentMode.Simulated.class)
public class MockPaymentGateway implements PaymentGateway {

    /** Début des identifiants simulés, inconnus de Mollie. */
    static final String ID_PREFIX = "tr_mock_";

    private static final Logger log = LoggerFactory.getLogger(MockPaymentGateway.class);
    private final Map<String, PaymentDetails> store = new ConcurrentHashMap<>();
    private final String demoUrl;

    public MockPaymentGateway(@Value("${app.payment.demo-url:http://localhost:3000/paiement-demo}") String demoUrl) {
        this.demoUrl = demoUrl;
        log.info("Paiement en ligne : SIMULÉ. Pour la page de test Mollie, mettre MOLLIE_API_KEY=test_... dans .env");
    }

    @Override
    public CreatePaymentResult createPayment(String invoiceNumber, BigDecimal amount, String currency, String description) {
        String id = ID_PREFIX + UUID.randomUUID().toString().substring(0, 8);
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
