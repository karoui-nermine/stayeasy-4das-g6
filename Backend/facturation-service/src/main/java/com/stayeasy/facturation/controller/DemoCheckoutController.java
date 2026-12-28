package com.stayeasy.facturation.controller;

import com.stayeasy.facturation.dto.InvoiceResponse;
import com.stayeasy.facturation.payment.MockPaymentGateway;
import com.stayeasy.facturation.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Page de paiement de démonstration : n'existe pas quand le vrai Mollie est activé (app.payment.mock=false). */
@RestController
@RequestMapping("/api/invoices/mollie/demo")
@ConditionalOnProperty(name = "app.payment.mock", havingValue = "true", matchIfMissing = true)
public class DemoCheckoutController {

    private final MockPaymentGateway gateway;
    private final InvoiceService service;

    public DemoCheckoutController(MockPaymentGateway gateway, InvoiceService service) {
        this.gateway = gateway;
        this.service = service;
    }

    @PostMapping("/{paymentId}/{result:paid|canceled}")
    @Operation(summary = "Terminer un paiement simulé (paid ou canceled)")
    public InvoiceResponse finish(@PathVariable String paymentId, @PathVariable String result) {
        service.verifyMolliePayment(paymentId); // 404 ou 403 si la facture n'est pas accessible à cette personne
        gateway.finish(paymentId, result);
        return service.verifyMolliePayment(paymentId);
    }
}
