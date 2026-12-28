package com.stayeasy.maintenance.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration RabbitMQ côté PRODUCTEUR (SCÉNARIO 2 - asynchrone).
 *
 * Maintenance publie sur l'exchange commun "stayeasy.events" avec une routing key.
 * Maintenance ne crée PAS de queue : comme dans l'atelier (la queue jobQueue est déclarée côté
 * Candidat, le consommateur), c'est le consommateur Notification qui crée sa queue durable
 * "notification.queue" et la relie à l'exchange avec la routing key "maintenance.completed".
 */
@Configuration
public class RabbitMQConfig {

    /** Exchange commun à tous les microservices StayEasy (type "topic"). */
    public static final String EXCHANGE = "stayeasy.events";

    /** Routing keys publiées par Maintenance. */
    public static final String ROUTING_KEY_CREATED = "maintenance.created";
    public static final String ROUTING_KEY_ASSIGNED = "maintenance.assigned";
    public static final String ROUTING_KEY_COMPLETED = "maintenance.completed";

    /** Déclare l'exchange (créé dans RabbitMQ s'il n'existe pas encore). */
    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    /** Les messages sont envoyés en JSON (lisibles dans l'interface http://localhost:15672). */
    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
