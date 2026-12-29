package com.stayeasy.colocation.listener;

import com.stayeasy.colocation.config.RabbitConfig;
import com.stayeasy.colocation.service.StayReservationService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/** Reçoit les réponses de reservation-service et de facturation-service pour les réservations de groupe. */
@Component
public class GroupBookingListener {
    private final StayReservationService service;

    public GroupBookingListener(StayReservationService service) {
        this.service = service;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void on(Map<String, Object> message, @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String key) {
        Long reservationId = ((Number) message.get("reservationId")).longValue();
        if (!RabbitConfig.BILLING_UPDATED.equals(key)) {
            service.onReservationStatus(reservationId, (String) message.get("status"));
            return;
        }
        Map<String, BigDecimal> shares = new HashMap<>();
        if (message.get("shares") instanceof Map<?, ?> received) {
            received.forEach((user, amount) -> shares.put(String.valueOf(user), new BigDecimal(String.valueOf(amount))));
        }
        service.onBilling(reservationId, (String) message.get("invoiceNumber"), (String) message.get("invoiceStatus"),
                new BigDecimal(String.valueOf(message.get("totalAmount"))), shares);
    }
}
