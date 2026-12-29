package com.stayeasy.facturation.payment;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Choix du paiement au démarrage. PAYMENT_MOCK=true : simulé ; false : Mollie ;
 * vide : Mollie si une clé de test est présente, simulé sinon.
 */
public final class PaymentMode {

    private PaymentMode() {
    }

    static boolean isSimulated(Environment env) {
        String mock = env.getProperty("app.payment.mock", "").trim();
        if (!mock.isEmpty()) return !"false".equalsIgnoreCase(mock);
        return env.getProperty("mollie.api-key", "").isBlank();
    }

    public static class Simulated implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return isSimulated(context.getEnvironment());
        }
    }

    public static class Mollie implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return !isSimulated(context.getEnvironment());
        }
    }
}
