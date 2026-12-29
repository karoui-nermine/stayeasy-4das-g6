package com.stayeasy.colocation.service;

import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayReservation;
import com.stayeasy.colocation.repository.StayReservationRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Demande à facturation-service (RabbitMQ) de partager les factures du groupe entre ses participants. */
@Component
public class GroupBilling {
    private final StayReservationRepository reservations;
    private final StayNotifier notifier;
    private final EventPublisher events;

    public GroupBilling(StayReservationRepository reservations, StayNotifier notifier, EventPublisher events) {
        this.reservations = reservations;
        this.notifier = notifier;
        this.events = events;
    }

    /** Le groupe a changé (arrivée, départ) : les parts sont recalculées. */
    public void requestAll(SharedStay stay) {
        reservations.findBySharedStayIdOrderByIdDesc(stay.getId()).stream()
                .filter(StayReservation::isActive).forEach(r -> request(stay, r));
    }

    public void request(SharedStay stay, StayReservation reservation) {
        events.publish("group-billing.requested", Map.of(
                "sharedStayId", stay.getId(),
                "reservationId", reservation.getReservationId(),
                "organizerId", stay.getCreatorId(),
                "memberIds", group(stay)));
    }

    /** Un message perdu (RabbitMQ arrêté) se voit ici : les parts ne correspondent pas au groupe actuel. */
    public boolean isOutdated(SharedStay stay, StayReservation reservation) {
        return reservation.isActive() && !reservation.getShares().keySet().equals(new HashSet<>(group(stay)));
    }

    private List<String> group(SharedStay stay) {
        List<String> group = new ArrayList<>(List.of(stay.getCreatorId()));
        group.addAll(notifier.participants(stay));
        return group;
    }
}
