package com.stayeasy.reservation.listener;

import com.stayeasy.reservation.service.ReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class PaymentListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentListener.class);

    private final ReservationService service;

    public PaymentListener(ReservationService service) {
        this.service = service;
    }

    @RabbitListener(queues = "reservation.payment")
    public void on(Map<String, Object> message, @Header(AmqpHeaders.RECEIVED_ROUTING_KEY) String key) {
        if (message == null || !(message.get("reservationId") instanceof Number id)) {
            log.warn("Message de paiement ignoré : reservationId absent ou non numérique, routingKey={}", key);
            return;
        }
        Long reservationId = id.longValue();
        if ("invoice.paid".equals(key)) {
            service.onPaymentSucceeded(reservationId, String.valueOf(message.get("invoiceId")));
        } else {
            service.onPaymentFailed(reservationId);
        }
    }
}
