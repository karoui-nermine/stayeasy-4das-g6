package com.stayeasy.facturation.controller;

import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.service.DeadLetterService;
import com.stayeasy.facturation.service.InvoiceDashboardService;
import com.stayeasy.facturation.service.InvoicePdfService;
import com.stayeasy.facturation.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

// Contrôleur REST exposant le CRUD, l'export PDF, la DLQ, les statistiques et les scénarios de facturation
@RestController
@RequestMapping("/api/invoices")
@Tag(name = "Factures", description = "CRUD, export PDF, DLQ RabbitMQ, résilience OpenFeign, statistiques et idempotence")
public class InvoiceController {

    private final InvoiceService service;
    private final InvoicePdfService pdfService;
    private final DeadLetterService deadLetterService;
    private final InvoiceDashboardService dashboardService;

    public InvoiceController(InvoiceService service,
                             InvoicePdfService pdfService,
                             DeadLetterService deadLetterService,
                             InvoiceDashboardService dashboardService) {
        this.service = service;
        this.pdfService = pdfService;
        this.deadLetterService = deadLetterService;
        this.dashboardService = dashboardService;
    }

    /** Sans « page » : un simple tableau, comme les autres services ; le tableau de bord du site compte ses éléments. */
    @GetMapping(params = "!page")
    @Operation(summary = "Lister toutes les factures visibles par l'utilisateur connecté")
    public List<InvoiceResponse> list(
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) String ownerId,
            @RequestParam(required = false) String userId) {
        return service.findAll(status, ownerId, userId);
    }

    @GetMapping(params = "page")
    @Operation(summary = "Rechercher et lister les factures avec filtres et pagination")
    public PageResponse<InvoiceResponse> all(
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) String ownerId,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return service.findAll(status, ownerId, userId, from, to, minAmount, maxAmount, page, size, sort);
    }

    @GetMapping("/stats")
    @Operation(summary = "Statistiques agrégées des factures (par statut, totaux et par mois)")
    public InvoiceStatsResponse stats(
            @RequestParam(required = false) String ownerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return service.getStats(ownerId, from, to);
    }

    @GetMapping("/stats/dashboard")
    @Operation(summary = "Tableau de bord : statuts, évolution et résumé par visiteur (filtres : visiteur, période)")
    public InvoiceDashboardResponse dashboard(
            @RequestParam(required = false) String visitor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return dashboardService.getDashboard(visitor, from, to);
    }

    @GetMapping("/admin/dead-letters")
    @Operation(summary = "Nombre et aperçu des messages en erreur dans la DLQ RabbitMQ")
    public Map<String, Object> deadLetters() {
        return deadLetterService.getDeadLetters();
    }

    @PostMapping("/admin/dead-letters/requeue")
    @Operation(summary = "Rejouer les messages de la DLQ RabbitMQ vers stayeasy.events")
    public Map<String, Object> requeueDeadLetters() {
        return deadLetterService.requeueDeadLetters();
    }

    @PostMapping("/admin/run-overdue-check")
    @Operation(summary = "Déclencher manuellement le contrôle d'échéance et d'annulation automatique")
    public OverdueCheckSummary runOverdueCheck() {
        return service.runOverdueCheck();
    }

    @PostMapping("/admin/send-test-mail")
    @Operation(summary = "Envoyer un email de test pour vérifier la configuration SMTP")
    public Map<String, String> sendTestMail(@RequestParam("to") String to) {
        return Map.of("result", service.sendTestMail(to));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Récupérer une facture par son ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Facture trouvée"),
            @ApiResponse(responseCode = "403", description = "Accès refusé"),
            @ApiResponse(responseCode = "404", description = "Facture introuvable")
    })
    public InvoiceResponse one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/{id}/pdf")
    @Operation(summary = "Exporter une facture au format PDF")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        Invoice invoice = service.getInvoiceEntityForPdf(id);
        byte[] bytes = pdfService.generate(invoice);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"facture-" + invoice.getInvoiceNumber() + ".pdf\"")
                .body(bytes);
    }

    @GetMapping("/reservation/{rid}")
    @Operation(summary = "Récupérer la facture associée à une réservation")
    public InvoiceResponse byReservation(@PathVariable Long rid) {
        return service.findByReservation(rid);
    }

    @PostMapping
    @Operation(summary = "Créer manuellement une facture (avec support optionnel de Idempotency-Key)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Facture créée"),
            @ApiResponse(responseCode = "200", description = "Facture existante renvoyée (idempotence)"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "403", description = "Accès refusé"),
            @ApiResponse(responseCode = "409", description = "Conflit (réservation ou ligne en doublon)")
    })
    public ResponseEntity<InvoiceResponse> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            // La Gateway n'accepte pas cet en-tête depuis un navigateur : le site envoie la clé en paramètre.
            @RequestParam(value = "idempotencyKey", required = false) String idempotencyParam,
            @Valid @RequestBody InvoiceCreateRequest request) {
        InvoiceService.InvoiceCreationResult result = service.createWithIdempotency(request, idempotencyKey != null ? idempotencyKey : idempotencyParam);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.invoice());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre à jour une facture émise (ISSUED)")
    public InvoiceResponse update(@PathVariable Long id, @Valid @RequestBody InvoiceUpdateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une facture ISSUED (refusé 409 si PAID ou CANCELLED)")
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @GetMapping("/{id}/lines")
    @Operation(summary = "Lister les lignes d'une facture")
    public List<InvoiceLineResponse> getLines(@PathVariable Long id) {
        return service.getLines(id);
    }

    @PostMapping("/{id}/lines")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajouter une ligne ITEM à une facture et régénérer FEE/TAX")
    public InvoiceLineResponse addLine(@PathVariable Long id, @Valid @RequestBody InvoiceLineRequest request) {
        return service.addLine(id, request);
    }

    @PutMapping("/{id}/lines/{lineId}")
    @Operation(summary = "Modifier une ligne ITEM et régénérer FEE/TAX")
    public InvoiceLineResponse updateLine(@PathVariable Long id,
                                          @PathVariable Long lineId,
                                          @Valid @RequestBody InvoiceLineRequest request) {
        return service.updateLine(id, lineId, request);
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une ligne ITEM et régénérer FEE/TAX")
    public void deleteLine(@PathVariable Long id, @PathVariable Long lineId) {
        service.deleteLine(id, lineId);
    }

    @PostMapping("/from-reservation/{reservationId}")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Scénario 1 (OpenFeign + Resilience4j) : créer une facture depuis GET /api/reservations/{id}")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Facture créée depuis la réservation"),
            @ApiResponse(responseCode = "404", description = "Réservation introuvable"),
            @ApiResponse(responseCode = "409", description = "Facture déjà existante pour cette réservation"),
            @ApiResponse(responseCode = "503", description = "Service reservation-service indisponible")
    })
    public InvoiceResponse createFromReservation(@PathVariable Long reservationId) {
        return service.createFromReservation(reservationId);
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Dupliquer une facture vers une nouvelle facture ISSUED")
    public InvoiceResponse duplicate(@PathVariable Long id) {
        return service.duplicate(id);
    }

    @PostMapping("/{id}/mark-sent")
    @Operation(summary = "Marquer une facture comme envoyée (sent_at)")
    public InvoiceResponse markSent(@PathVariable Long id) {
        return service.markSent(id);
    }

    @PostMapping("/{id}/pay")
    @Operation(summary = "Payer une facture (ISSUED -> PAID)")
    public InvoiceResponse pay(@PathVariable Long id, @RequestBody(required = false) PaymentRequest request) {
        return service.pay(id, request != null ? request.getPaymentRef() : null);
    }

    @PostMapping("/{id}/pay-online")
    @Operation(summary = "Créer (ou réutiliser) un paiement en ligne Mollie pour une facture ISSUED")
    public OnlinePaymentResponse payOnline(@PathVariable Long id) {
        return service.payOnline(id);
    }

    @PostMapping("/{id}/promo-code")
    @Operation(summary = "Appliquer un code promo à une facture ISSUED")
    public InvoiceResponse applyPromoCode(@PathVariable Long id, @Valid @RequestBody PromoCodeInput input) {
        return service.applyPromoCode(id, input.code());
    }

    @DeleteMapping("/{id}/promo-code")
    @Operation(summary = "Retirer le code promo d'une facture ISSUED")
    public InvoiceResponse removePromoCode(@PathVariable Long id) {
        return service.removePromoCode(id);
    }

    @PostMapping("/mollie/webhook")
    @Operation(summary = "Webhook public Mollie (lit uniquement l'id et vérifie via GET /payments/{id})")
    public ResponseEntity<Void> mollieWebhook(@RequestParam(value = "id", required = false) String id,
                                              @RequestBody(required = false) Map<String, Object> body) {
        String paymentId = id;
        if ((paymentId == null || paymentId.isBlank()) && body != null && body.get("id") != null) {
            paymentId = String.valueOf(body.get("id"));
        }
        service.handleMollieWebhook(paymentId);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/mollie/verify/{paymentId}")
    @Operation(summary = "Vérification manuelle d'un paiement Mollie par son identifiant")
    public InvoiceResponse verifyMollie(@PathVariable String paymentId) {
        return service.verifyMolliePayment(paymentId);
    }

    @PostMapping("/{id}/verify")
    @Operation(summary = "Vérifier / valider le paiement d'une facture (ISSUED -> PAID)")
    public InvoiceResponse verify(@PathVariable Long id) {
        return service.verify(id);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Annuler une facture (ISSUED -> CANCELLED) avec motif obligatoire")
    public InvoiceResponse cancelWithReason(@PathVariable Long id,
                                            @Valid @RequestBody CancelInvoiceRequest request) {
        return service.cancel(id, request.getReason());
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "Annuler une facture (compatibilité) avec motif optionnel")
    public InvoiceResponse cancel(@PathVariable Long id,
                                  @RequestBody(required = false) CancelInvoiceRequest request) {
        String reason = (request != null && request.getReason() != null && !request.getReason().isBlank())
                ? request.getReason()
                : "CANCELLED_BY_USER";
        return service.cancel(id, reason);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Changer le statut d'une facture avec contrôle des transitions")
    public InvoiceResponse updateStatus(@PathVariable Long id,
                                        @Valid @RequestBody InvoiceStatusUpdateRequest request) {
        return service.updateStatus(id, request);
    }

    @PostMapping("/test/simulate-reservation-confirmed")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Scénario 2 (Test RabbitMQ) : publie un événement reservation.confirmed sur stayeasy.events")
    public Map<String, Object> simulateReservationConfirmed(
            @Valid @RequestBody ReservationConfirmedEventRequest request) {
        return service.simulateReservationConfirmed(request);
    }
}
