package com.stayeasy.facturation.payment;

import com.stayeasy.facturation.exception.ResourceNotFoundException;
import com.stayeasy.facturation.exception.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Conditional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** Client HTTP Mollie v2 (MODE TEST uniquement) basé sur RestClient. */
@Component
@Conditional(PaymentMode.Mollie.class)
public class MollieClient implements PaymentGateway {

    static final String NOT_CONFIGURED = "Paiement en ligne non configuré : dans le fichier .env, mettez MOLLIE_API_KEY=test_... "
            + "(votre clé de test Mollie), ou PAYMENT_MOCK=true pour un paiement simulé, puis relancez docker compose up -d";

    private static final Logger log = LoggerFactory.getLogger(MollieClient.class);
    private final boolean configured;
    private final RestClient restClient;
    private final String redirectUrl;
    private final String webhookUrl;

    public MollieClient(@Value("${mollie.api-key:}") String apiKey,
                        @Value("${mollie.base-url:https://api.mollie.com/v2}") String baseUrl,
                        @Value("${mollie.redirect-url:http://localhost:3000/payment-return}") String redirectUrl,
                        @Value("${mollie.webhook-url:}") String webhookUrl) {
        if (apiKey != null && apiKey.startsWith("live_")) {
            throw new IllegalStateException("REFUSÉ : MOLLIE_API_KEY commence par 'live_'. Seul le mode TEST ('test_') est autorisé.");
        }
        // Sans clé, le service démarre quand même : seul le bouton Payer répond avec une explication.
        this.configured = apiKey != null && apiKey.startsWith("test_");
        if (configured) log.info("Paiement en ligne : page de test Mollie");
        else log.warn(NOT_CONFIGURED);
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout((int) Duration.ofSeconds(5).toMillis());
        rf.setReadTimeout((int) Duration.ofSeconds(10).toMillis());

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(rf)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.redirectUrl = redirectUrl;
        this.webhookUrl = webhookUrl;
    }

    @Override
    @SuppressWarnings("unchecked")
    public CreatePaymentResult createPayment(String invoiceNumber, BigDecimal amount, String currency, String description) {
        if (!configured) throw new ServiceUnavailableException(NOT_CONFIGURED);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", Map.of(
                "currency", currency,
                "value", amount.setScale(2, RoundingMode.HALF_UP).toPlainString()
        ));
        body.put("description", description);
        body.put("redirectUrl", redirectUrl);
        if (webhookUrl != null && !webhookUrl.isBlank()) {
            body.put("webhookUrl", webhookUrl);
        }
        body.put("metadata", Map.of("invoiceNumber", invoiceNumber));

        try {
            Map<String, Object> resp = restClient.post()
                    .uri("/payments")
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new ServiceUnavailableException(res.getStatusCode().value() == 401
                                ? "Clé Mollie refusée : vérifiez MOLLIE_API_KEY dans le fichier .env"
                                : "Erreur Mollie (" + res.getStatusCode().value() + ") lors de la création du paiement");
                    })
                    .body(Map.class);

            if (resp == null || resp.get("id") == null) {
                throw new ServiceUnavailableException("Réponse Mollie invalide lors de la création du paiement");
            }
            String paymentId = String.valueOf(resp.get("id"));
            String checkoutUrl = null;
            if (resp.get("_links") instanceof Map<?, ?> links && links.get("checkout") instanceof Map<?, ?> checkout) {
                Object href = checkout.get("href");
                if (href != null) checkoutUrl = String.valueOf(href);
            }
            return new CreatePaymentResult(paymentId, checkoutUrl);
        } catch (ServiceUnavailableException e) {
            throw e;
        } catch (RestClientException e) {
            throw new ServiceUnavailableException("Mollie indisponible : " + e.getMessage());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public PaymentDetails getPayment(String paymentId) {
        // Paiement commencé en mode simulé, avant l'ajout de la clé : inconnu de Mollie, un nouveau peut être créé
        if (paymentId.startsWith(MockPaymentGateway.ID_PREFIX)) {
            return new PaymentDetails(paymentId, "expired", null, null, null);
        }
        if (!configured) throw new ServiceUnavailableException(NOT_CONFIGURED);
        try {
            Map<String, Object> resp = restClient.get()
                    .uri("/payments/{id}", paymentId)
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (req, res) -> {
                        throw new ResourceNotFoundException("Paiement Mollie introuvable : " + paymentId);
                    })
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new ServiceUnavailableException("Erreur Mollie (" + res.getStatusCode().value() + ") lors de la consultation du paiement");
                    })
                    .body(Map.class);

            if (resp == null) {
                throw new ServiceUnavailableException("Réponse Mollie vide pour le paiement " + paymentId);
            }
            String status = resp.get("status") != null ? String.valueOf(resp.get("status")) : "unknown";
            String currency = null;
            BigDecimal amount = null;
            if (resp.get("amount") instanceof Map<?, ?> amt) {
                currency = amt.get("currency") != null ? String.valueOf(amt.get("currency")) : null;
                if (amt.get("value") != null) {
                    amount = new BigDecimal(String.valueOf(amt.get("value"))).setScale(2, RoundingMode.HALF_UP);
                }
            }
            String invoiceNumber = null;
            if (resp.get("metadata") instanceof Map<?, ?> meta && meta.get("invoiceNumber") != null) {
                invoiceNumber = String.valueOf(meta.get("invoiceNumber"));
            }
            return new PaymentDetails(paymentId, status, currency, amount, invoiceNumber);
        } catch (ResourceNotFoundException | ServiceUnavailableException e) {
            throw e;
        } catch (RestClientException e) {
            throw new ServiceUnavailableException("Mollie indisponible : " + e.getMessage());
        }
    }

    @Override
    public boolean cancelPayment(String paymentId) {
        if (!configured) throw new ServiceUnavailableException(NOT_CONFIGURED);
        try {
            restClient.delete().uri("/payments/{id}", paymentId).retrieve().toBodilessEntity();
            return true;
        } catch (HttpClientErrorException e) {
            return false; // paiement non annulable chez Mollie
        } catch (RestClientException e) {
            throw new ServiceUnavailableException("Mollie indisponible : " + e.getMessage());
        }
    }
}
