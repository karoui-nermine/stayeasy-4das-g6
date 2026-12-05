package com.stayeasy.maintenance.messaging;

import com.stayeasy.maintenance.config.RabbitConfig;
import com.stayeasy.maintenance.entity.Maintenance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * PRODUCTEUR RabbitMQ (SCÉNARIO 2 - asynchrone).
 * Il dépose un message dans l'exchange puis continue SANS attendre de réponse.
 */
@Component
public class MaintenanceEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public MaintenanceEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /** Une nouvelle demande a été enregistrée. */
    public void publishCreated(Maintenance m) {
        publish(RabbitConfig.ROUTING_KEY_CREATED, m);
    }

    /** Une intervention vient d'être terminée. */
    public void publishCompleted(Maintenance m) {
        publish(RabbitConfig.ROUTING_KEY_COMPLETED, m);
    }

    private void publish(String routingKey, Maintenance m) {
        MaintenanceEvent event = MaintenanceEvent.from(m, routingKey);
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, event);
            log.info("[RabbitMQ] Evenement publie -> exchange={}, routingKey={}, maintenanceId={}, userId={}",
                    RabbitConfig.EXCHANGE, routingKey, m.getId(), m.getReporterId());
        } catch (AmqpException e) {
            // La demande est déjà enregistrée dans MySQL : on ne fait pas échouer la requête
            // si RabbitMQ est momentanément indisponible, on le signale dans les logs.
            log.error("[RabbitMQ] Echec de publication de {} pour la demande #{} : {}",
                    routingKey, m.getId(), e.getMessage());
        }
    }
}
