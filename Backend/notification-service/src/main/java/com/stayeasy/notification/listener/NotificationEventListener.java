package com.stayeasy.notification.listener;

import com.stayeasy.notification.config.RabbitConfig;
import com.stayeasy.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationService service;

    public NotificationEventListener(NotificationService service) {
        this.service = service;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onEvent(
            Map<String, Object> message,
            @Header(name = AmqpHeaders.RECEIVED_ROUTING_KEY, required = false) String routingKey) {
        String effectiveKey = (routingKey != null && !routingKey.isBlank())
                ? routingKey
                : String.valueOf(message.getOrDefault("type", "system.event"));
        log.info("Événement RabbitMQ reçu : routingKey={}, payload={}", effectiveKey, message);
        service.handleEvent(effectiveKey, message);
    }
}
