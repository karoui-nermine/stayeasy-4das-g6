package com.stayeasy.reservation.service;

import feign.FeignException;
import com.stayeasy.reservation.client.AccommodationClient;
import com.stayeasy.reservation.client.InvoiceClient;
import com.stayeasy.reservation.dto.AccommodationDto;
import com.stayeasy.reservation.dto.InvoiceDto;
import com.stayeasy.reservation.dto.ReservationAvailability;
import com.stayeasy.reservation.dto.ReservationRequest;
import com.stayeasy.reservation.dto.ReservationResponse;
import com.stayeasy.reservation.dto.ReservationUpdateRequest;
import com.stayeasy.reservation.dto.RoomDto;
import com.stayeasy.reservation.entity.Reservation;
import com.stayeasy.reservation.entity.ReservationStatus;
import com.stayeasy.reservation.exception.BadRequestException;
import com.stayeasy.reservation.exception.ConflictException;
import com.stayeasy.reservation.exception.ForbiddenException;
import com.stayeasy.reservation.exception.ResourceNotFoundException;
import com.stayeasy.reservation.exception.ServiceUnavailableException;
import com.stayeasy.reservation.mapper.ReservationMapper;
import com.stayeasy.reservation.repository.ReservationRepository;
import com.stayeasy.reservation.security.CurrentUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final EntityManager entityManager;

    public ReservationService(ReservationRepository repository, ReservationMapper mapper,
                              AccommodationClient accommodationClient, EventPublisher events,
                              InvoiceClient invoiceClient, CurrentUser currentUser,
                              EntityManager entityManager) {
        this.repository = repository;
        this.mapper = mapper;
        this.accommodationClient = accommodationClient;
        this.events = events;
        this.invoiceClient = invoiceClient;
        this.currentUser = currentUser;
        this.entityManager = entityManager;
    }

    // ---------- READ ----------

    /** Administrateur : tout. Propriétaire : les réservations de ses logements. Voyageur : les siennes. */
    public List<ReservationResponse> findAll() {
        List<Reservation> visible;
        if (currentUser.isAdmin()) visible = repository.findAll();
        else if (currentUser.isOwner()) visible = findReceived(currentUser.id());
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

    /** Réserver est réservé au voyageur : le propriétaire, lui, répond aux demandes. */
    public ReservationResponse create(ReservationRequest request) {
        if (currentUser.isOwner() && !currentUser.isAdmin()) {
            throw new ForbiddenException("Accès refusé : un propriétaire ne crée pas de réservation, il accepte ou refuse les demandes");
        }
        if (!request.getCheckOut().isAfter(request.getCheckIn())) {
            throw new BadRequestException("Données invalides : la date de départ doit suivre la date d'arrivée");
        }
        checkNotPast(request.getCheckIn());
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
        Reservation r = getOwnBooking(id, "changer les dates de");
        lock(r);
        if (!"PENDING".equals(r.getStatus())) {
            throw new ConflictException("Réservation non modifiable");
        }

        LocalDate newCheckIn = request.getCheckIn() != null ? request.getCheckIn() : r.getCheckIn();
        LocalDate newCheckOut = request.getCheckOut() != null ? request.getCheckOut() : r.getCheckOut();

        if (!newCheckOut.isAfter(newCheckIn)) {
            throw new BadRequestException("Données invalides : la date de départ doit suivre la date d'arrivée");
        }
        checkNotPast(newCheckIn);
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
        events.publish("reservation.updated", mapper.toUpdatedEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Dates et disponibilité d'une demande, montrées au propriétaire avant qu'il accepte ou refuse. */
    public ReservationAvailability availability(Long id) {
        Reservation r = getEntity(id);
        if (!currentUser.isAdmin()) checkMyAccommodation(r, "vérifier");
        return checkAvailability(r, roomIsAvailable(r));
    }

    @Transactional
    public ReservationResponse confirm(Long id) {
        Reservation r = getEntity(id);
        String ownerId = currentUser.isAdmin() ? r.getOwnerId() : checkMyAccommodation(r, "confirmer");
        boolean roomAvailable = roomIsAvailable(r);
        lock(r);
        if (!"PENDING".equals(r.getStatus())) {
            throw new ConflictException("Seule une réservation en attente peut être confirmée");
        }
        // Revérifié ici, après le verrou : la situation a pu changer depuis l'affichage de la demande.
        String problem = checkAvailability(r, roomAvailable).problem();
        if (problem != null) {
            throw new ConflictException("Impossible d'accepter : " + problem);
        }
        r.setOwnerId(ownerId);
        moveTo(r, ReservationStatus.CONFIRMED);
        return saveAndPublish(r, "reservation.confirmed");
    }

    /** Refus d'une demande par le propriétaire du logement. La raison est envoyée au voyageur. */
    @Transactional
    public ReservationResponse reject(Long id, String reason) {
        Reservation r = getEntity(id);
        String ownerId = checkMyAccommodation(r, "refuser");
        lock(r);
        if (!"PENDING".equals(r.getStatus())) {
            throw new ConflictException("Seule une réservation en attente peut être refusée");
        }
        checkInvoiceUnpaid(id, "refuser");
        r.setOwnerId(ownerId);
        r.setRejectionReason(reason.trim());
        moveTo(r, ReservationStatus.REJECTED);
        // Même événement qu'une annulation (la facture est annulée, le voyageur prévenu) ; status=REJECTED les distingue.
        return saveAndPublish(r, "reservation.cancelled");
    }

    /** Annulation par le voyageur (ou l'administrateur). Le propriétaire, lui, refuse la demande avec une raison. */
    @Transactional
    public ReservationResponse cancel(Long id) {
        Reservation r = getOwnBooking(id, "annuler");
        lock(r);
        if ("CANCELLED".equals(r.getStatus())) {
            throw new ConflictException("Déjà annulée");
        }
        moveTo(r, ReservationStatus.CANCELLED);
        r.setCancelReason("CLIENT_CANCELLED");
        return saveAndPublish(r, "reservation.cancelled");
    }

    // ---------- DELETE ----------

    @Transactional
    public void delete(Long id) {
        Reservation r = getOwnBooking(id, "supprimer");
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
    @Transactional
    public void onPaymentSucceeded(Long reservationId, String invoiceId) {
        repository.findById(reservationId).ifPresent(r -> {
            lock(r);
            r.setPaymentId(invoiceId);
            if ("PENDING".equals(r.getStatus()) && datesTaken(r)) {
                moveTo(r, ReservationStatus.CANCELLED);
                r.setCancelReason("DATES_UNAVAILABLE");
            } else if ("PENDING".equals(r.getStatus())) {
                moveTo(r, ReservationStatus.CONFIRMED);
            }
            if ("CONFIRMED".equals(r.getStatus())) {
                saveAndPublish(r, "reservation.confirmed");
            } else {
                // Payée trop tard : elle reste refusée ou annulée, et la facturation marque la facture à rembourser.
                log.warn("Paiement reçu pour la réservation {} déjà {} : à rembourser", reservationId, r.getStatus());
                saveAndPublish(r, "reservation.cancelled");
            }
        });
    }

    /** Appele par le listener RabbitMQ quand le paiement echoue ou expire, ou quand la facture est annulee. */
    @Transactional
    public void onPaymentFailed(Long reservationId, String cancelReason) {
        repository.findById(reservationId).ifPresent(r -> {
            lock(r);
            if (r.getPaymentId() != null || !statusOf(r).canMoveTo(ReservationStatus.CANCELLED)) {
                log.info("Échec de paiement ignoré : réservation {} déjà payée ou {}", reservationId, r.getStatus());
                return;
            }
            moveTo(r, ReservationStatus.CANCELLED);
            r.setCancelReason(cancelReason);
            saveAndPublish(r, "reservation.cancelled");
        });
    }

    // ---------- Helpers ----------
    /** Réservation lisible par la personne connectée : le client, le propriétaire du logement ou l'administrateur. */
    private Reservation getAccessible(Long id) {
        Reservation r = getEntity(id);
        if (!currentUser.isAdmin() && !currentUser.id().equals(r.getGuestId())
                && !(currentUser.isOwner() && currentUser.id().equals(currentOwnerId(r)))) {
            throw new ForbiddenException("Accès refusé : cette réservation appartient à un autre client");
        }
        return r;
    }

    /** Changer les dates, annuler ou supprimer : réservé au voyageur qui a réservé, ou à l'administrateur. */
    private Reservation getOwnBooking(Long id, String action) {
        Reservation r = getEntity(id);
        if (!currentUser.isAdmin() && !currentUser.id().equals(r.getGuestId())) {
            throw new ForbiddenException("Accès refusé : seul le voyageur peut " + action + " cette réservation");
        }
        return r;
    }

    /** Vérifie que la personne connectée possède le logement de la réservation, et renvoie son identifiant. */
    private String checkMyAccommodation(Reservation r, String action) {
        if (!currentUser.isOwner() || !currentUser.id().equals(currentOwnerId(r))) {
            throw new ForbiddenException("Accès refusé : seul le propriétaire du logement peut " + action + " cette réservation");
        }
        return currentUser.id();
    }

    /**
     * Propriétaire actuel du logement, demandé à accommodation-service : l'ownerId copié dans la réservation peut
     * être vide ou ancien. Il ne sert que si la chambre n'existe plus. Sans réponse, l'accès est refusé (503).
     */
    private String currentOwnerId(Reservation r) {
        try {
            RoomDto room = accommodationClient.getRoom(r.getRoomId());
            if (room == null || room.getAccommodationId() == null) return r.getOwnerId();
            return accommodationClient.getAccommodation(room.getAccommodationId()).getOwnerId();
        } catch (FeignException.NotFound e) {
            return r.getOwnerId();
        } catch (Exception e) {
            throw ownershipUnknown(e);
        }
    }

    /** Réservations des chambres dont la personne est le propriétaire actuel, selon accommodation-service. */
    private List<Reservation> findReceived(String userId) {
        Map<Long, String> ownerByRoom = new HashMap<>();
        try {
            Map<Long, String> ownerByHome = new HashMap<>();
            for (AccommodationDto home : accommodationClient.getAccommodations()) ownerByHome.put(home.getId(), home.getOwnerId());
            for (RoomDto room : accommodationClient.getRooms()) ownerByRoom.put(room.getId(), ownerByHome.get(room.getAccommodationId()));
        } catch (Exception e) {
            throw ownershipUnknown(e);
        }
        List<Long> myRooms = ownerByRoom.entrySet().stream()
                .filter(room -> userId.equals(room.getValue())).map(Map.Entry::getKey).toList();
        return repository.findByOwnerIdOrRoomIdIn(userId, myRooms).stream()
                .filter(r -> userId.equals(ownerByRoom.containsKey(r.getRoomId()) ? ownerByRoom.get(r.getRoomId()) : r.getOwnerId()))
                .toList();
    }

    private ServiceUnavailableException ownershipUnknown(Exception e) {
        log.warn("Propriétaire non vérifiable : {}", e.getMessage());
        return new ServiceUnavailableException(
                "Service Accommodation indisponible : impossible de vérifier le propriétaire du logement. Réessayez dans un instant");
    }

    /** Verrouille les réservations de la chambre puis relit celle-ci, qui a pu changer pendant l'attente. */
    private void lock(Reservation r) {
        repository.lockActiveByRoom(r.getRoomId());
        try {
            entityManager.refresh(r);
        } catch (EntityNotFoundException e) {
            throw new ResourceNotFoundException("Réservation introuvable : " + r.getId());
        }
    }

    private static void checkNotPast(LocalDate checkIn) {
        if (checkIn.isBefore(LocalDate.now())) {
            throw new BadRequestException("Données invalides : la date d'arrivée est déjà passée");
        }
    }

    private ReservationAvailability checkAvailability(Reservation r, boolean roomAvailable) {
        boolean datesValid = !r.getCheckIn().isBefore(LocalDate.now()) && r.getCheckOut().isAfter(r.getCheckIn());
        boolean datesFree = !datesTaken(r);
        String problem = !datesValid ? "la date d'arrivée est déjà passée"
                : !roomAvailable ? "la chambre n'est pas disponible"
                : !datesFree ? "une autre réservation confirmée occupe déjà cette chambre à ces dates"
                : null;
        return new ReservationAvailability(datesValid, roomAvailable, datesFree, problem);
    }

    /** Même règle qu'à la réservation : la chambre doit exister et être DISPONIBLE dans accommodation-service. */
    private boolean roomIsAvailable(Reservation r) {
        try {
            RoomDto room = accommodationClient.getRoom(r.getRoomId());
            return room != null && "DISPONIBLE".equals(room.getStatus());
        } catch (FeignException.NotFound e) {
            return false;
        } catch (Exception e) {
            log.warn("Disponibilité non vérifiable : {}", e.getMessage());
            throw new ServiceUnavailableException(
                    "Service Accommodation indisponible : impossible de vérifier la chambre. Réessayez dans un instant");
        }
    }

    private boolean datesTaken(Reservation r) {
        return repository.overlapsConfirmed(r.getRoomId(), r.getCheckIn(), r.getCheckOut(), r.getId());
    }

    private static ReservationStatus statusOf(Reservation r) {
        return ReservationStatus.valueOf(r.getStatus());
    }

    private static void moveTo(Reservation r, ReservationStatus target) {
        if (!statusOf(r).canMoveTo(target)) {
            throw new ConflictException("Passage impossible de " + r.getStatus() + " à " + target);
        }
        r.setStatus(target.name());
    }

    /** Si RabbitMQ ne répond pas, la transaction est annulée : le statut ne change pas sans prévenir les autres services. */
    private ReservationResponse saveAndPublish(Reservation r, String event) {
        Reservation saved = repository.saveAndFlush(r);
        events.publish(event, mapper.toEvent(saved));
        return mapper.toResponse(saved);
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