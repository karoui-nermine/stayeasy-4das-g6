package com.stayeasy.reservation.client;

import com.stayeasy.reservation.dto.InvoiceDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Facture d'une réservation, lue avec le jeton de la personne connectée. */
@FeignClient(name = "facturation", configuration = InvoiceClientConfiguration.class)
public interface InvoiceClient {

    @GetMapping("/api/invoices/reservation/{reservationId}")
    InvoiceDto findByReservation(@PathVariable("reservationId") Long reservationId);

    /** Relit le paiement chez Mollie et renvoie la facture avec le statut du paiement. */
    @GetMapping("/api/invoices/mollie/verify/{paymentId}")
    InvoiceDto verifyPayment(@PathVariable("paymentId") String paymentId);
}
