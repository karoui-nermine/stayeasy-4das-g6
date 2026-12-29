package com.stayeasy.facturation.listener;

import com.stayeasy.facturation.service.GroupBillingService;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Demandes de partage envoyées par colocation-service (group-billing.requested). */
@Component
public class GroupBillingListener {
    private final GroupBillingService service;

    public GroupBillingListener(GroupBillingService service) {
        this.service = service;
    }

    @RabbitListener(queues = "facturation.group")
    public void on(Map<String, Object> message) {
        if (!(message.get("reservationId") instanceof Number reservationId) || !(message.get("sharedStayId") instanceof Number stayId)
                || message.get("organizerId") == null || !(message.get("memberIds") instanceof List<?> ids)) {
            throw new AmqpRejectAndDontRequeueException("Message group-billing.requested invalide");
        }
        String organizerId = String.valueOf(message.get("organizerId"));
        List<String> memberIds = ids.stream().map(String::valueOf).distinct().toList();
        if (!memberIds.contains(organizerId)) {
            throw new AmqpRejectAndDontRequeueException("Message group-billing.requested invalide : organisateur absent du groupe");
        }
        service.saveGroup(reservationId.longValue(), stayId.longValue(), organizerId, memberIds);
    }
}
