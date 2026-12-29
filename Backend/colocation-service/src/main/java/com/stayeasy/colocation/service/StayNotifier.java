package com.stayeasy.colocation.service;

import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayMember;
import com.stayeasy.colocation.repository.StayMemberRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Annonce ce qui se passe dans un séjour (événements colocation.*). notification-service écrit le message de chacun :
 * userId (la personne concernée), organizerId (le créateur) et memberIds (les participants).
 */
@Component
public class StayNotifier {
    private final StayMemberRepository members;
    private final EventPublisher events;

    public StayNotifier(StayMemberRepository members, EventPublisher events) {
        this.members = members;
        this.events = events;
    }

    /** Prévient le créateur et tous les participants acceptés. */
    public void group(String event, SharedStay stay, Map<String, Object> details) {
        send(event, stay, true, participants(stay), details);
    }

    /** Prévient seulement les participants : le créateur est déjà informé par un autre service. */
    public void participantsOnly(String event, SharedStay stay, Map<String, Object> details) {
        send(event, stay, false, participants(stay), details);
    }

    /** Prévient le créateur, et la personne donnée dans details (userId). */
    public void organizer(String event, SharedStay stay, Map<String, Object> details) {
        send(event, stay, true, List.of(), details);
    }

    /** Prévient seulement la personne donnée dans details (userId). */
    public void person(String event, SharedStay stay, String userId) {
        send(event, stay, false, List.of(), Map.of("userId", userId));
    }

    public void send(String event, SharedStay stay, boolean organizer, Collection<String> memberIds, Map<String, Object> details) {
        Map<String, Object> payload = new HashMap<>(details);
        payload.put("eventId", "coloc-" + UUID.randomUUID());
        payload.put("sharedStayId", stay.getId());
        payload.put("title", stay.getTitle());
        if (organizer) payload.put("organizerId", stay.getCreatorId());
        payload.put("memberIds", List.copyOf(memberIds));
        events.publish("colocation." + event, payload);
    }

    public List<String> participants(SharedStay stay) {
        return members.findBySharedStayId(stay.getId()).stream()
                .filter(m -> "ACCEPTED".equals(m.getMembershipStatus()))
                .map(StayMember::getUserId)
                .filter(id -> !id.equals(stay.getCreatorId())).distinct().toList();
    }
}
