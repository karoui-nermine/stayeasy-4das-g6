package com.stayeasy.facturation;

import com.stayeasy.facturation.exception.ServiceUnavailableException;
import com.stayeasy.facturation.payment.MockPaymentGateway;
import com.stayeasy.facturation.payment.MollieClient;
import com.stayeasy.facturation.payment.PaymentGateway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Le paiement choisi au démarrage selon le fichier .env : un collègue sans clé doit pouvoir payer. */
class PaymentModeTest {

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withUserConfiguration(MockPaymentGateway.class, MollieClient.class);

    private void expectGateway(Class<? extends PaymentGateway> type, String mock, String key) {
        app.withPropertyValues("app.payment.mock=" + mock, "mollie.api-key=" + key)
                .run(context -> assertInstanceOf(type, context.getBean(PaymentGateway.class)));
    }

    @Test
    void withoutAKeyThePaymentIsSimulated() {
        app.run(context -> assertInstanceOf(MockPaymentGateway.class, context.getBean(PaymentGateway.class)));
        expectGateway(MockPaymentGateway.class, "", "");
        expectGateway(MockPaymentGateway.class, "true", "test_abc");
    }

    @Test
    void aTestKeyIsEnoughToUseMollie() {
        expectGateway(MollieClient.class, "", "test_abc");
        expectGateway(MollieClient.class, "false", "test_abc");
    }

    @Test
    void mollieWithoutAKeyStartsAndExplainsWhatIsMissing() {
        app.withPropertyValues("app.payment.mock=false", "mollie.api-key=").run(context -> {
            assertNull(context.getStartupFailure());
            PaymentGateway gateway = context.getBean(PaymentGateway.class);
            String message = assertThrows(ServiceUnavailableException.class,
                    () -> gateway.createPayment("INV-1", BigDecimal.TEN, "EUR", "Facture")).getMessage();
            assertTrue(message.contains("MOLLIE_API_KEY=test_"), message);
        });
    }

    @Test
    void aSimulatedPaymentIsOverOnceMollieIsEnabled() {
        app.withPropertyValues("mollie.api-key=test_abc").run(context ->
                assertEquals("expired", context.getBean(PaymentGateway.class).getPayment("tr_mock_1234").status()));
    }
}
