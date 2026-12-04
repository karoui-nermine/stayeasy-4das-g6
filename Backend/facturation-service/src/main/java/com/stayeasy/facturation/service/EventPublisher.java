package com.stayeasy.facturation.service;

import com.stayeasy.facturation.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

/** Publie les événements métier sur l'exchange RabbitMQ commun. */
@Service
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public EventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(String routingKey, Map<String, Object> payload) {
        rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, payload);
        log.info("Événement RabbitMQ publié : routingKey={}, payload={}", routingKey, payload);
    }

    public void publishSafely(String routingKey, Map<String, Object> payload) {
        try {
            publish(routingKey, payload);
        } catch (Exception e) {
            log.warn("Publication RabbitMQ ignorée (broker indisponible) pour {} : {}", routingKey, e.getMessage());
        }
    }
}
