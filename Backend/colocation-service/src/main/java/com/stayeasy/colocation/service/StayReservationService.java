package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.AccommodationClient;
import com.stayeasy.colocation.dto.*;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayReservation;
import com.stayeasy.colocation.exception.*;
import com.stayeasy.colocation.repository.StayReservationRepository;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Réservation du groupe : appels directs à reservation-service, factures et parts reçues de facturation-service. */
@Service
public class StayReservationService {
    private static final Logger log = LoggerFactory.getLogger(StayReservationService.class);
    private final StayReservationRepository repository;
    private final SharedStayService stays;
    private final ReservationGateway reservations;
    private final AccommodationClient accommodationClient;
    private final GroupBilling billing;
    private final StayNotifier notifier;
    private final CurrentUserService currentUser;
    private final UserNames names;

    public StayReservationService(StayReservationRepository repository, SharedStayService stays, ReservationGateway reservations,
                                  AccommodationClient accommodationClient, GroupBilling billing, StayNotifier notifier,
                                  CurrentUserService currentUser, UserNames names) {
        this.repository = repository;
        this.stays = stays;
        this.reservations = reservations;
        this.accommodationClient = accommodationClient;
        this.billing = billing;
        this.notifier = notifier;
        this.currentUser = currentUser;
        this.names = names;
    }

    /** L'organisateur voit le statut lu en direct ; les participants, le dernier statut reçu. */
    @Transactional
    public List<StayReservationResponse> findAll(Long stayId) {
        SharedStay stay = stays.requireStay(stayId);
        stays.requireMemberOrOrganizer(stay);
        List<StayReservation> rows = repository.findBySharedStayIdOrderByIdDesc(stayId);
        if (stay.getCreatorId().equals(currentUser.id())) {
            for (StayReservation row : rows) {
                if (row.isActive()) refresh(stay, row);
                if (billing.isOutdated(stay, row)) billing.request(stay, row);
            }
        }
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional
    public StayReservationResponse create(Long stayId, Long roomId) {
        SharedStay stay = stays.requireStayForUpdate(stayId);
        stays.requireOrganizer(stay);
        if (!currentUser.hasRole("VOYAGEUR_ETUDIANT")) {
            throw new ForbiddenException("Ce séjour est dans votre hébergement : vous n'avez pas de chambre à réserver");
        }
        stays.requirePlanningOpen(stay);
        if (stay.getStartDate().isBefore(LocalDate.now())) throw new ConflictException("Le séjour a déjà commencé");
        if (!stay.getEndDate().isAfter(stay.getStartDate())) {
            throw new BadRequestException("Il faut au moins une nuit pour réserver une chambre");
        }
        RoomDto room = fetchRoom(roomId);
        if (!stay.getAccommodationId().equals(room.getAccommodationId())) {
            throw new BadRequestException("Cette chambre n'est pas dans l'hébergement du séjour");
        }
        ReservationDto reservation = reservations.create(new ReservationCreateDto(roomId, currentUser.id(),
                names.displayName(currentUser.id()), stay.getStartDate(), stay.getEndDate()));
        StayReservation row = new StayReservation();
        row.setSharedStayId(stayId);
        row.setReservationId(reservation.getId());
        row.setRoomLabel("Chambre " + room.getNumber() + (room.getType() == null ? "" : " · " + room.getType()));
        row.setStatus(reservation.getStatus());
        repository.save(row);
        billing.request(stay, row);
        notifier.participantsOnly("reservation-requested", stay, Map.of("subject", row.getRoomLabel()));
        return toResponse(row);
    }

    @Transactional
    public StayReservationResponse cancel(Long stayId, Long reservationId) {
        SharedStay stay = stays.requireStay(stayId);
        stays.requireOrganizer(stay);
        StayReservation row = repository.lockByReservationId(reservationId)
                .filter(r -> r.getSharedStayId().equals(stayId))
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable pour ce séjour"));
        if (!row.isActive()) throw new ConflictException("Cette réservation est déjà terminée");
        changeStatus(stay, row, reservations.cancel(reservationId).getStatus());
        return toResponse(row);
    }

    /** RabbitMQ : le propriétaire a répondu, ou la réservation a été annulée. */
    @Transactional
    public void onReservationStatus(Long reservationId, String status) {
        repository.lockByReservationId(reservationId)
                .ifPresent(row -> changeStatus(stays.requireStay(row.getSharedStayId()), row, status));
    }

    /** RabbitMQ : facturation-service a créé, modifié ou encaissé la facture du groupe. */
    @Transactional
    public void onBilling(Long reservationId, String invoiceNumber, String invoiceStatus, BigDecimal total, Map<String, BigDecimal> shares) {
        repository.lockByReservationId(reservationId).ifPresent(row -> {
            boolean paidNow = "PAID".equals(invoiceStatus) && !"PAID".equals(row.getInvoiceStatus());
            row.setInvoiceNumber(invoiceNumber);
            row.setInvoiceStatus(invoiceStatus);
            row.setTotalAmount(total);
            row.getShares().clear();
            row.getShares().putAll(shares);
            repository.save(row);
            if (paidNow) {
                Map<String, Object> details = new HashMap<>();
                details.put("subject", row.getRoomLabel());
                details.put("shares", shares);
                notifier.participantsOnly("billing-paid", stays.requireStay(row.getSharedStayId()), details);
            }
        });
    }

    private void refresh(SharedStay stay, StayReservation row) {
        try {
            changeStatus(stay, row, reservations.get(row.getReservationId()).getStatus());
        } catch (RuntimeException e) {
            log.warn("Statut de la réservation {} non relu : {}", row.getReservationId(), e.getMessage());
        }
    }

    private void changeStatus(SharedStay stay, StayReservation row, String status) {
        if (status == null || status.equals(row.getStatus())) return;
        row.setStatus(status);
        repository.save(row);
        notifier.participantsOnly("CONFIRMED".equals(status) ? "reservation-confirmed" : "reservation-cancelled",
                stay, Map.of("subject", row.getRoomLabel()));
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

    private StayReservationResponse toResponse(StayReservation r) {
        return new StayReservationResponse(r.getReservationId(), r.getRoomLabel(), r.getStatus(), r.getInvoiceNumber(),
                r.getInvoiceStatus(), r.getTotalAmount(), r.getShares().entrySet().stream()
                .map(s -> new StayReservationResponse.Share(s.getKey(), s.getValue())).toList());
    }
}
