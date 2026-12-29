package com.stayeasy.colocation.service;

import com.stayeasy.colocation.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

/** Publie les événements métier sur l'exchange RabbitMQ commun. */
@Service
public class EventPublisher {
    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);
    private final RabbitTemplate rabbitTemplate;

    public EventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /** Envoi après l'enregistrement en base : une action annulée ne prévient personne, et RabbitMQ arrêté ne bloque pas l'action. */
    public void publish(String routingKey, Map<String, Object> payload) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(routingKey, payload);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { send(routingKey, payload); }
        });
    }

    private void send(String routingKey, Map<String, Object> payload) {
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, payload);
            log.info("Événement RabbitMQ publié : {} (séjour {})", routingKey, payload.get("sharedStayId"));
        } catch (RuntimeException e) {
            log.warn("Événement RabbitMQ non publié ({}) : {}", routingKey, e.getMessage());
        }
    }
}
