package com.stayeasy.facturation.controller;

import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// Contrôleur REST exposant le CRUD et les scénarios de facturation
@RestController
@RequestMapping("/api/invoices")
@Tag(name = "Factures", description = "CRUD factures et lignes, OpenFeign reservation-service et simulation RabbitMQ")
public class InvoiceController {

    private final InvoiceService service;

    public InvoiceController(InvoiceService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lister les factures (filtres optionnels userId, ownerId, status)")
    public List<InvoiceResponse> all(@RequestParam(required = false) String userId,
                                     @RequestParam(required = false) String ownerId,
                                     @RequestParam(required = false) InvoiceStatus status) {
        return service.findAll(userId, ownerId, status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Récupérer une facture par son ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Facture trouvée"),
            @ApiResponse(responseCode = "404", description = "Facture introuvable")
    })
    public InvoiceResponse one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/reservation/{rid}")
    @Operation(summary = "Récupérer la facture associée à une réservation")
    public InvoiceResponse byReservation(@PathVariable Long rid) {
        return service.findByReservation(rid);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer manuellement une facture (et ses lignes)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Facture créée"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "409", description = "Une facture existe déjà pour cette réservation")
    })
    public InvoiceResponse create(@Valid @RequestBody InvoiceCreateRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre à jour une facture émise (ISSUED)")
    public InvoiceResponse update(@PathVariable Long id, @Valid @RequestBody InvoiceUpdateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une facture et ses lignes en cascade")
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
    @Operation(summary = "Ajouter une ligne à une facture et recalculer le total")
    public InvoiceLineResponse addLine(@PathVariable Long id, @Valid @RequestBody InvoiceLineRequest request) {
        return service.addLine(id, request);
    }

    @PutMapping("/{id}/lines/{lineId}")
    @Operation(summary = "Modifier une ligne d'une facture et recalculer le total")
    public InvoiceLineResponse updateLine(@PathVariable Long id,
                                          @PathVariable Long lineId,
                                          @Valid @RequestBody InvoiceLineRequest request) {
        return service.updateLine(id, lineId, request);
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une ligne d'une facture et recalculer le total")
    public void deleteLine(@PathVariable Long id, @PathVariable Long lineId) {
        service.deleteLine(id, lineId);
    }

    @PostMapping("/from-reservation/{reservationId}")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Scénario 1 (OpenFeign) : créer une facture depuis GET /api/reservations/{id}")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Facture créée depuis la réservation"),
            @ApiResponse(responseCode = "404", description = "Réservation introuvable"),
            @ApiResponse(responseCode = "409", description = "Facture déjà existante pour cette réservation"),
            @ApiResponse(responseCode = "503", description = "Service reservation-service indisponible")
    })
    public InvoiceResponse createFromReservation(@PathVariable Long reservationId) {
        return service.createFromReservation(reservationId);
    }

    @PostMapping("/{id}/pay")
    @Operation(summary = "Payer une facture (ISSUED -> PAID)")
    public InvoiceResponse pay(@PathVariable Long id, @RequestBody(required = false) PaymentRequest request) {
        return service.pay(id, request != null ? request.getPaymentRef() : null);
    }

    @PostMapping("/{id}/verify")
    @Operation(summary = "Vérifier / valider le paiement d'une facture (ISSUED -> PAID)")
    public InvoiceResponse verify(@PathVariable Long id) {
        return service.verify(id);
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "Annuler une facture (ISSUED -> CANCELLED)")
    public InvoiceResponse cancel(@PathVariable Long id) {
        return service.cancel(id);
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
