package com.stayeasy.facturation.service;

import com.stayeasy.facturation.client.ReservationClient;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceLine;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.exception.BadRequestException;
import com.stayeasy.facturation.exception.ConflictException;
import com.stayeasy.facturation.exception.ResourceNotFoundException;
import com.stayeasy.facturation.exception.ServiceUnavailableException;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.repository.InvoiceLineRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import feign.FeignException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class InvoiceService {

    private final InvoiceRepository repository;
    private final InvoiceLineRepository lineRepository;
    private final InvoiceMapper mapper;
    private final EventPublisher events;
    private final ReservationClient reservationClient;

    public InvoiceService(InvoiceRepository repository,
                          InvoiceLineRepository lineRepository,
                          InvoiceMapper mapper,
                          EventPublisher events,
                          ReservationClient reservationClient) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.mapper = mapper;
        this.events = events;
        this.reservationClient = reservationClient;
    }

    public List<InvoiceResponse> findAll(String userId, String ownerId, InvoiceStatus status) {
        List<Invoice> list = userId != null ? repository.findByUserId(userId)
                : ownerId != null ? repository.findByOwnerId(ownerId)
                : status != null ? repository.findByStatus(status)
                : repository.findAll();
        return list.stream().map(mapper::toResponse).toList();
    }

    public InvoiceResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
    }

    public InvoiceResponse findByReservation(Long reservationId) {
        return mapper.toResponse(repository.findByReservationId(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable pour la réservation " + reservationId)));
    }

    @Transactional
    public InvoiceResponse create(InvoiceCreateRequest req) {
        if (req.getReservationId() != null && repository.existsByReservationId(req.getReservationId())) {
            throw new ConflictException("Une facture existe déjà pour la réservation " + req.getReservationId());
        }
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(uniqueInvoiceNumber(req.getReservationId()));
        invoice.setReservationId(req.getReservationId());
        invoice.setUserId(req.getUserId());
        invoice.setOwnerId(req.getOwnerId());
        invoice.setCustomerName(req.getCustomerName());
        invoice.setCurrency(req.getCurrency() != null && !req.getCurrency().isBlank() ? req.getCurrency() : "TND");
        invoice.setStatus(InvoiceStatus.ISSUED);
        invoice.setExpiresAt(req.getExpiresAt() != null ? req.getExpiresAt() : LocalDateTime.now().plusDays(7));
        invoice.setPaymentUrl("http://localhost:3000/#pay-" + invoice.getInvoiceNumber());

        if (req.getLines() != null) {
            for (InvoiceLineRequest lineReq : req.getLines()) {
                invoice.addLine(mapper.toLineEntity(lineReq));
            }
        }
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.created", createdEvent(saved));
        return mapper.toResponse(saved);
    }

    @Transactional
    public InvoiceResponse update(Long id, InvoiceUpdateRequest req) {
        Invoice invoice = getEntity(id);
        ensureEditable(invoice);

        if (req.getOwnerId() != null) invoice.setOwnerId(req.getOwnerId());
        if (req.getCustomerName() != null && !req.getCustomerName().isBlank()) {
            invoice.setCustomerName(req.getCustomerName());
        }
        if (req.getCurrency() != null && !req.getCurrency().isBlank()) {
            invoice.setCurrency(req.getCurrency());
        }
        if (req.getExpiresAt() != null) {
            invoice.setExpiresAt(req.getExpiresAt());
        }
        if (req.getLines() != null) {
            invoice.clearLines();
            repository.flush();
            for (InvoiceLineRequest lineReq : req.getLines()) {
                invoice.addLine(mapper.toLineEntity(lineReq));
            }
        }
        invoice.recalculateTotal();
        return mapper.toResponse(repository.save(invoice));
    }

    @Transactional
    public void delete(Long id) {
        Invoice invoice = getEntity(id);
        repository.delete(invoice);
    }

    public List<InvoiceLineResponse> getLines(Long invoiceId) {
        getEntity(invoiceId);
        return lineRepository.findByInvoiceIdOrderByIdAsc(invoiceId).stream()
                .map(mapper::toLineResponse)
                .toList();
    }

    @Transactional
    public InvoiceLineResponse addLine(Long invoiceId, InvoiceLineRequest req) {
        Invoice invoice = getEntity(invoiceId);
        ensureEditable(invoice);

        InvoiceLine line = mapper.toLineEntity(req);
        invoice.addLine(line);
        Invoice saved = repository.save(invoice);
        InvoiceLine persisted = saved.getLines().get(saved.getLines().size() - 1);
        return mapper.toLineResponse(persisted);
    }

    @Transactional
    public InvoiceLineResponse updateLine(Long invoiceId, Long lineId, InvoiceLineRequest req) {
        Invoice invoice = getEntity(invoiceId);
        ensureEditable(invoice);

        InvoiceLine line = invoice.getLines().stream()
                .filter(l -> l.getId().equals(lineId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ligne introuvable : " + lineId));

        line.setDescription(req.getDescription());
        line.setQuantity(req.getQuantity());
        line.setUnitPrice(req.getUnitPrice());
        line.computeLineTotal();
        invoice.recalculateTotal();
        repository.save(invoice);
        return mapper.toLineResponse(line);
    }

    @Transactional
    public void deleteLine(Long invoiceId, Long lineId) {
        Invoice invoice = getEntity(invoiceId);
        ensureEditable(invoice);

        InvoiceLine line = invoice.getLines().stream()
                .filter(l -> l.getId().equals(lineId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ligne introuvable : " + lineId));

        invoice.removeLine(line);
        repository.save(invoice);
    }

    /** Scénario 1 (OpenFeign) : récupère la réservation via Eureka et crée la facture et ses lignes. */
    @Transactional
    public InvoiceResponse createFromReservation(Long reservationId) {
        if (repository.existsByReservationId(reservationId)) {
            throw new ConflictException("Une facture existe déjà pour la réservation " + reservationId);
        }
        ReservationDto reservation;
        try {
            reservation = reservationClient.getReservation(reservationId);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Réservation introuvable : " + reservationId);
        } catch (FeignException e) {
            throw new ServiceUnavailableException("Service reservation-service indisponible (" + e.status() + ")");
        } catch (Exception e) {
            throw new ServiceUnavailableException("Service reservation-service indisponible : " + e.getMessage());
        }
        if (reservation == null) {
            throw new ResourceNotFoundException("Réservation introuvable : " + reservationId);
        }
        Invoice invoice = mapper.fromReservationDto(reservation);
        invoice.setInvoiceNumber(uniqueInvoiceNumber(reservationId));
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.created", createdEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Passe une facture de ISSUED à PAID (avec génération de paymentRef si absent). */
    @Transactional
    public InvoiceResponse pay(Long id, String paymentRef) {
        Invoice invoice = getEntity(id);
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Transition invalide : une facture " + invoice.getStatus() + " ne peut pas être payée");
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(LocalDateTime.now());
        invoice.setPaymentRef(paymentRef != null && !paymentRef.isBlank()
                ? paymentRef
                : "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.paid", paymentEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Alias conservé pour compatibilité : vérifie / marque la facture comme payée. */
    @Transactional
    public InvoiceResponse verify(Long id) {
        return pay(id, null);
    }

    /** Passe une facture de ISSUED à CANCELLED. */
    @Transactional
    public InvoiceResponse cancel(Long id) {
        Invoice invoice = getEntity(id);
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Transition invalide : une facture " + invoice.getStatus() + " ne peut pas être annulée");
        }
        invoice.setStatus(InvoiceStatus.CANCELLED);
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.cancelled", paymentEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Met à jour le statut avec contrôle strict des transitions. */
    @Transactional
    public InvoiceResponse updateStatus(Long id, InvoiceStatusUpdateRequest req) {
        if (req.getStatus() == InvoiceStatus.PAID) {
            return pay(id, req.getPaymentRef());
        }
        if (req.getStatus() == InvoiceStatus.CANCELLED) {
            return cancel(id);
        }
        throw new ConflictException("Transition invalide vers le statut " + req.getStatus());
    }

    /** Scénario 2 (RabbitMQ) : écoute reservation.confirmed, crée la facture + lignes sans doublon et publie invoice.created. */
    @Transactional
    public void onReservationConfirmed(Long reservationId, Map<String, Object> message) {
        if (repository.existsByReservationId(reservationId)) {
            return;
        }
        try {
            Invoice invoice = mapper.fromReservationEvent(reservationId, message);
            invoice.setInvoiceNumber(uniqueInvoiceNumber(reservationId));
            Invoice saved = repository.save(invoice);
            events.publish("invoice.created", createdEvent(saved));
        } catch (DataIntegrityViolationException ignored) {
            // Idempotence en cas de messages concurrents pour la même réservation
        }
    }

    /** Événement reservation.requested : crée la facture (idempotent). */
    @Transactional
    public void onReservationRequested(Long reservationId, Map<String, Object> message) {
        if (repository.existsByReservationId(reservationId)) {
            return;
        }
        try {
            Invoice invoice = mapper.fromReservationEvent(reservationId, message);
            invoice.setInvoiceNumber(uniqueInvoiceNumber(reservationId));
            Invoice saved = repository.save(invoice);
            events.publishSafely("invoice.created", createdEvent(saved));
        } catch (DataIntegrityViolationException ignored) {
        }
    }

    /** Événement reservation.cancelled : annule la facture si elle est encore émise (ISSUED). */
    @Transactional
    public void onReservationCancelled(Long reservationId) {
        repository.findByReservationId(reservationId).ifPresent(i -> {
            if (i.getStatus() == InvoiceStatus.ISSUED) {
                i.setStatus(InvoiceStatus.CANCELLED);
                repository.save(i);
            }
        });
    }

    /** Endpoint de test : publie un événement reservation.confirmed dans RabbitMQ. */
    public Map<String, Object> simulateReservationConfirmed(ReservationConfirmedEventRequest req) {
        if (!req.getEndDate().isAfter(req.getStartDate())) {
            throw new BadRequestException("endDate doit être strictement postérieure à startDate");
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("reservationId", req.getReservationId());
        payload.put("userId", req.getUserId());
        payload.put("totalPrice", req.getTotalPrice());
        payload.put("roomId", req.getRoomId());
        payload.put("startDate", req.getStartDate().toString());
        payload.put("endDate", req.getEndDate().toString());
        if (req.getCustomerName() != null) payload.put("customerName", req.getCustomerName());
        if (req.getOwnerId() != null) payload.put("ownerId", req.getOwnerId());
        try {
            events.publish("reservation.confirmed", payload);
        } catch (Exception e) {
            throw new ServiceUnavailableException("RabbitMQ indisponible : " + e.getMessage());
        }
        return payload;
    }

    private void ensureEditable(Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Impossible de modifier une facture au statut " + invoice.getStatus());
        }
    }

    private String uniqueInvoiceNumber(Long reservationId) {
        String candidate = mapper.generateInvoiceNumber(reservationId);
        if (!repository.existsByInvoiceNumber(candidate)) {
            return candidate;
        }
        return candidate + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
    }

    private Map<String, Object> createdEvent(Invoice i) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("invoiceId", i.getId());
        payload.put("invoiceNumber", i.getInvoiceNumber());
        payload.put("reservationId", i.getReservationId());
        payload.put("userId", i.getUserId());
        payload.put("totalAmount", i.getTotalAmount());
        payload.put("currency", i.getCurrency());
        payload.put("status", i.getStatus().name());
        payload.put("linesCount", i.getLines().size());
        return payload;
    }

    private Map<String, Object> paymentEvent(Invoice i) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("invoiceId", i.getId());
        payload.put("invoiceNumber", i.getInvoiceNumber());
        payload.put("reservationId", i.getReservationId());
        payload.put("userId", i.getUserId());
        payload.put("paymentRef", i.getPaymentRef());
        payload.put("status", i.getStatus().name());
        return payload;
    }

    private Invoice getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable : " + id));
    }
}
