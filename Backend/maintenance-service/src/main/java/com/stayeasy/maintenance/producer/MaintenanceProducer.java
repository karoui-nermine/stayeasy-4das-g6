package com.stayeasy.maintenance.producer;

import com.stayeasy.maintenance.config.RabbitMQConfig;
import com.stayeasy.maintenance.entity.Maintenance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * PRODUCTEUR RabbitMQ (SCÉNARIO 2 - asynchrone), comme JobProducer dans l'atelier RabbitMQ.
 *
 * - @Service : Spring peut l'injecter dans MaintenanceService.
 * - RabbitTemplate : composant Spring AMQP qui publie les messages (configuré par Spring Boot).
 * - convertAndSend(exchange, routingKey, message) : convertit le message (ici en JSON) et le publie.
 * Le producteur dépose le message puis continue SANS attendre de réponse.
 *
 * Différence avec l'atelier : l'atelier publie un texte directement dans une queue (exchange par défaut).
 * StayEasy publie un objet JSON dans l'exchange commun "stayeasy.events" avec une routing key :
 * c'est le consommateur (Notification) qui crée sa queue et choisit les routing keys qu'il écoute.
 */
@Service
public class MaintenanceProducer {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public MaintenanceProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /** Une nouvelle demande a été enregistrée. */
    public void publishCreated(Maintenance m, String ownerId) {
        publish(RabbitMQConfig.ROUTING_KEY_CREATED, m, ownerId);
    }

    /** Un technicien vient d'être affecté (Notification le prévient). */
    public void publishAssigned(Maintenance m, String ownerId) {
        publish(RabbitMQConfig.ROUTING_KEY_ASSIGNED, m, ownerId);
    }

    /** Une intervention vient d'être terminée (Notification prévient l'utilisateur). */
    public void publishCompleted(Maintenance m, String ownerId) {
        publish(RabbitMQConfig.ROUTING_KEY_COMPLETED, m, ownerId);
    }

    private void publish(String routingKey, Maintenance m, String ownerId) {
        MaintenanceEvent event = MaintenanceEvent.from(m, routingKey);
        event.setOwnerId(ownerId);
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, routingKey, event);
            log.info("[RabbitMQ] Evenement publie -> exchange={}, routingKey={}, maintenanceId={}, userId={}",
                    RabbitMQConfig.EXCHANGE, routingKey, m.getId(), m.getReporterId());
        } catch (AmqpException e) {
            // La demande est déjà enregistrée dans MySQL : on ne fait pas échouer la requête
            // si RabbitMQ est momentanément indisponible, on le signale dans les logs.
            log.error("[RabbitMQ] Echec de publication de {} pour la demande #{} : {}",
                    routingKey, m.getId(), e.getMessage());
        }
    }
}
