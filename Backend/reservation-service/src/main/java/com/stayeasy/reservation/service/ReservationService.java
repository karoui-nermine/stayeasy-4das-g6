package com.stayeasy.reservation.service;

import feign.FeignException;
import com.stayeasy.reservation.client.AccommodationClient;
import com.stayeasy.reservation.client.InvoiceClient;
import com.stayeasy.reservation.dto.InvoiceDto;
import com.stayeasy.reservation.dto.ReservationRequest;
import com.stayeasy.reservation.dto.ReservationResponse;
import com.stayeasy.reservation.dto.ReservationUpdateRequest;
import com.stayeasy.reservation.dto.RoomDto;
import com.stayeasy.reservation.entity.Reservation;
import com.stayeasy.reservation.exception.BadRequestException;
import com.stayeasy.reservation.exception.ConflictException;
import com.stayeasy.reservation.exception.ForbiddenException;
import com.stayeasy.reservation.exception.ResourceNotFoundException;
import com.stayeasy.reservation.exception.ServiceUnavailableException;
import com.stayeasy.reservation.mapper.ReservationMapper;
import com.stayeasy.reservation.repository.ReservationRepository;
import com.stayeasy.reservation.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final ReservationRepository repository;
    private final ReservationMapper mapper;
    private final AccommodationClient accommodationClient;
    private final EventPublisher events;
    private final InvoiceClient invoiceClient;
    private final CurrentUser currentUser;

    public ReservationService(ReservationRepository repository, ReservationMapper mapper,
                              AccommodationClient accommodationClient, EventPublisher events,
                              InvoiceClient invoiceClient, CurrentUser currentUser) {
        this.repository = repository;
        this.mapper = mapper;
        this.accommodationClient = accommodationClient;
        this.events = events;
        this.invoiceClient = invoiceClient;
        this.currentUser = currentUser;
    }

    // ---------- READ ----------

    public List<ReservationResponse> findAll() {
        List<Reservation> visible;
        if (currentUser.isAdmin()) visible = repository.findAll();
        else if (currentUser.isOwner()) visible = repository.findByOwnerIdOrGuestId(currentUser.id(), currentUser.id());
        else visible = repository.findByGuestId(currentUser.id());
        return visible.stream().map(mapper::toResponse).toList();
    }

    public ReservationResponse findById(Long id) {
        return mapper.toResponse(getAccessible(id));
    }

    public List<ReservationResponse> findByUser(String userId) {
        if (!currentUser.isAdmin() && !currentUser.id().equals(userId)) {
            throw new ForbiddenException("Accès refusé : ces réservations appartiennent à un autre client");
        }
        return repository.findByGuestId(userId).stream().map(mapper::toResponse).toList();
    }

    public boolean hasUpcomingReservations(List<Long> roomIds) {
        return !roomIds.isEmpty()
                && repository.hasUpcomingReservations(roomIds, LocalDate.now());
    }

    // ---------- CREATE ----------

    public ReservationResponse create(ReservationRequest request) {
        if (!request.getCheckOut().isAfter(request.getCheckIn())) {
            throw new BadRequestException("Données invalides : la date de départ doit suivre la date d'arrivée");
        }
        RoomDto room = fetchRoom(request.getRoomId());
        if (!"DISPONIBLE".equals(room.getStatus())
                || repository.overlaps(request.getRoomId(), request.getCheckIn(), request.getCheckOut())) {
            throw new ConflictException("Chambre indisponible");
        }
        long nights = ChronoUnit.DAYS.between(request.getCheckIn(), request.getCheckOut());
        Reservation reservation = mapper.toEntity(request);
        reservation.setId(null);
        reservation.setStatus("PENDING");
        // Le client et le propriétaire ne viennent jamais du navigateur : jeton vérifié et accommodation-service.
        if (!currentUser.isAdmin()) {
            reservation.setGuestId(currentUser.id());
        }
        reservation.setOwnerId(findOwnerId(room));
        reservation.setTotalAmount(room.getPrice().multiply(BigDecimal.valueOf(nights)));
        reservation.setExpiresAt(LocalDateTime.now().plusMinutes(15));
        Reservation saved = repository.save(reservation);
        events.publish("reservation.requested", mapper.toEvent(saved));
        return mapper.toResponse(saved);
    }

    // ---------- UPDATE ----------

    @Transactional
    public ReservationResponse update(Long id, ReservationUpdateRequest request) {
        Reservation r = getAccessible(id);
        if (!"PENDING".equals(r.getStatus())) {
            throw new ConflictException("Réservation non modifiable");
        }

        LocalDate newCheckIn = request.getCheckIn() != null ? request.getCheckIn() : r.getCheckIn();
        LocalDate newCheckOut = request.getCheckOut() != null ? request.getCheckOut() : r.getCheckOut();

        if (!newCheckOut.isAfter(newCheckIn)) {
            throw new BadRequestException("Données invalides : la date de départ doit suivre la date d'arrivée");
        }
        if (repository.overlapsExcluding(r.getRoomId(), newCheckIn, newCheckOut, id)) {
            throw new ConflictException("Chambre indisponible sur ces dates");
        }

        checkInvoiceUnpaid(id, "changer les dates de");

        // Le prix par nuit reste celui du moment de la réservation
        long oldNights = ChronoUnit.DAYS.between(r.getCheckIn(), r.getCheckOut());
        if (r.getTotalAmount() != null && oldNights > 0) {
            BigDecimal perNight = r.getTotalAmount()
                    .divide(BigDecimal.valueOf(oldNights), 2, RoundingMode.HALF_UP);
            long newNights = ChronoUnit.DAYS.between(newCheckIn, newCheckOut);
            r.setTotalAmount(perNight.multiply(BigDecimal.valueOf(newNights)));
        }

        r.setCheckIn(newCheckIn);
        r.setCheckOut(newCheckOut);
        Reservation saved = repository.saveAndFlush(r);
        // facturation-service recalcule la facture ; si RabbitMQ ne répond pas, les dates ne changent pas non plus.
        events.publish("reservation.updated", mapper.toEvent(saved));
        return mapper.toResponse(saved);
    }

    public ReservationResponse confirm(Long id) {
        Reservation r = getEntity(id);
        if (!currentUser.isAdmin() && !isMyAccommodation(r)) {
            throw new ForbiddenException("Accès refusé : seul le propriétaire du logement peut confirmer cette réservation");
        }
        if (!"PENDING".equals(r.getStatus())) {
            throw new ConflictException("Seule une réservation en attente peut être confirmée");
        }
        r.setStatus("CONFIRMED");
        repository.save(r);
        events.publish("reservation.confirmed", mapper.toEvent(r));
        return mapper.toResponse(r);
    }

    public ReservationResponse cancel(Long id) {
        Reservation r = getAccessible(id);
        if ("CANCELLED".equals(r.getStatus())) {
            throw new ConflictException("Déjà annulée");
        }
        r.setStatus("CANCELLED");
        r.setCancelReason("CLIENT_CANCELLED");
        repository.save(r);
        events.publish("reservation.cancelled", mapper.toEvent(r));
        return mapper.toResponse(r);
    }

    // ---------- DELETE ----------

    @Transactional
    public void delete(Long id) {
        Reservation r = getAccessible(id);
        if ("CONFIRMED".equals(r.getStatus())) {
            throw new ConflictException("Annulez la réservation avant de la supprimer");
        }
        checkInvoiceUnpaid(id, "supprimer");
        boolean wasPending = "PENDING".equals(r.getStatus());
        repository.delete(r);
        repository.flush();
        if (wasPending) {
            // La facture impayée est annulée ; si RabbitMQ ne répond pas, la réservation n'est pas supprimée non plus.
            r.setStatus("CANCELLED");
            events.publish("reservation.cancelled", mapper.toEvent(r));
        }
    }

    // ---------- Appelés par les listeners RabbitMQ ----------

    /** Appele par le listener RabbitMQ quand la facture est payee. */
    public void onPaymentSucceeded(Long reservationId, String invoiceId) {
        repository.findById(reservationId).ifPresent(r -> {
            r.setStatus("CONFIRMED");
            r.setPaymentId(invoiceId);
            repository.save(r);
            events.publish("reservation.confirmed", mapper.toEvent(r));
        });
    }

    /** Appele par le listener RabbitMQ quand le paiement echoue ou expire. */
    public void onPaymentFailed(Long reservationId) {
        repository.findById(reservationId).ifPresent(r -> {
            r.setStatus("CANCELLED");
            r.setCancelReason("PAYMENT_REFUSED");
            repository.save(r);
            events.publish("reservation.cancelled", mapper.toEvent(r));
        });
    }

    // ---------- Helpers ----------
    /** Réservation accessible à la personne connectée : le client, le propriétaire du logement ou l'administrateur. */
    private Reservation getAccessible(Long id) {
        Reservation r = getEntity(id);
        if (!currentUser.isAdmin() && !currentUser.id().equals(r.getGuestId()) && !isMyAccommodation(r)) {
            throw new ForbiddenException("Accès refusé : cette réservation appartient à un autre client");
        }
        return r;
    }

    private boolean isMyAccommodation(Reservation r) {
        return currentUser.isOwner() && currentUser.id().equals(r.getOwnerId());
    }

    /** Refuse un changement quand la facture est payée ou qu'un paiement est ouvert à l'ancien montant. */
    private void checkInvoiceUnpaid(Long reservationId, String action) {
        InvoiceDto invoice;
        try {
            invoice = invoiceClient.findByReservation(reservationId);
            if (!"PAID".equals(invoice.getStatus()) && !"CANCELLED".equals(invoice.getStatus())
                    && invoice.getGatewayPaymentRef() != null) {
                invoice = invoiceClient.verifyPayment(invoice.getGatewayPaymentRef());
            }
        } catch (FeignException.NotFound e) {
            return; // pas de facture pour cette réservation
        } catch (Exception e) {
            log.warn("Facture de la réservation {} illisible : {}", reservationId, e.getMessage());
            throw new ServiceUnavailableException("Service Facturation indisponible : réessayez dans un instant");
        }
        if ("PAID".equals(invoice.getStatus())) {
            throw new ConflictException("Impossible de " + action + " cette réservation : sa facture "
                    + invoice.getInvoiceNumber() + " est déjà payée");
        }
        if (Set.of("open", "pending", "authorized").contains(String.valueOf(invoice.getGatewayPaymentStatus()))) {
            throw new ConflictException("Impossible de " + action + " cette réservation : un paiement est en cours pour sa facture "
                    + invoice.getInvoiceNumber() + ". Terminez-le, ou attendez son expiration");
        }
    }


    private RoomDto fetchRoom(Long roomId) {
        try {
            return accommodationClient.getRoom(roomId);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Chambre introuvable");
        } catch (Exception e) {
            throw new ServiceUnavailableException("Service Accommodation indisponible");
        }
    }

    /** Propriétaire de l'hébergement, à prévenir par notification. Son absence ne bloque pas la réservation. */
    private String findOwnerId(RoomDto room) {
        if (room.getAccommodationId() == null) {
            return null;
        }
        try {
            return accommodationClient.getAccommodation(room.getAccommodationId()).getOwnerId();
        } catch (Exception e) {
            log.warn("Propriétaire introuvable pour l'hébergement {} : {}", room.getAccommodationId(), e.getMessage());
            return null;
        }
    }

    private Reservation getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable : " + id));
    }
}