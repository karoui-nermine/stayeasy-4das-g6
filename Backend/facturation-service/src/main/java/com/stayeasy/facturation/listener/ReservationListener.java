package com.stayeasy.facturation.listener;

import com.stayeasy.facturation.service.InvoiceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.util.Map;

// Consommateur asynchrone des événements de réservation
@Component
public class ReservationListener {

    private static final Logger log = LoggerFactory.getLogger(ReservationListener.class);

    private final InvoiceService service;

    public ReservationListener(InvoiceService service) {
        this.service = service;
    }

    @RabbitListener(queues = "facturation.queue")
    public void on(Map<String, Object> message, @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String key) {
        if (message == null || !(message.get("reservationId") instanceof Number)) {
            log.warn("Message RabbitMQ invalide (reservationId absent ou non numérique) -> DLQ directe, routingKey={}", key);
            throw new AmqpRejectAndDontRequeueException("Message invalide : reservationId manquant");
        }
        Long reservationId = ((Number) message.get("reservationId")).longValue();
        log.info("Événement RabbitMQ reçu : routingKey={}, reservationId={}", key, reservationId);
        if ("reservation.confirmed".equals(key)) {
            if (message.get("userId") == null || (message.get("totalPrice") == null && message.get("totalAmount") == null)) {
                throw new AmqpRejectAndDontRequeueException("Message reservation.confirmed invalide : userId ou montant (totalPrice/totalAmount) manquant");
            }
            service.onReservationConfirmed(reservationId, message);
        } else if ("reservation.requested".equals(key)) {
            service.onReservationRequested(reservationId, message);
        } else if ("reservation.updated".equals(key)) {
            if (!(message.get("totalAmount") instanceof Number)) {
                throw new AmqpRejectAndDontRequeueException("Message reservation.updated invalide : totalAmount manquant");
            }
            service.onReservationUpdated(reservationId, message);
        } else if ("reservation.cancelled".equals(key)) {
            String reason = message.get("reason") != null ? String.valueOf(message.get("reason")) : null;
            service.onReservationCancelled(reservationId, reason);
        }
    }
}
