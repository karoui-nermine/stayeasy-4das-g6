package com.stayeasy.facturation.listener;

import com.stayeasy.facturation.service.InvoiceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
        if (message == null || message.get("reservationId") == null) {
            log.warn("Message RabbitMQ ignoré (reservationId absent) sur routingKey={}", key);
            return;
        }
        Long reservationId = ((Number) message.get("reservationId")).longValue();
        log.info("Événement RabbitMQ reçu : routingKey={}, reservationId={}", key, reservationId);
        if ("reservation.confirmed".equals(key)) {
            service.onReservationConfirmed(reservationId, message);
        } else if ("reservation.requested".equals(key)) {
            service.onReservationRequested(reservationId, message);
        } else if ("reservation.cancelled".equals(key)) {
            service.onReservationCancelled(reservationId);
        }
    }
}
