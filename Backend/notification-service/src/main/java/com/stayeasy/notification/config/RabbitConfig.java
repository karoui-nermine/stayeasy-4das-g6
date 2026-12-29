package com.stayeasy.notification.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String QUEUE = "notification.queue";

    /** File d'erreur : messages en échec après les reprises bornées (voir application.properties). */
    public static final String DLX = "notification.dlx";
    public static final String DLQ = "notification.dlq";

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX);
    }

    @Bean
    public Queue deadLetterQueue() {
        return new Queue(DLQ, true);
    }

    @Bean
    public Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange()).with(DLQ);
    }

    /** Après la dernière tentative, le message est republié dans notification.dlq au lieu d'être relivré en boucle. */
    @Bean
    public MessageRecoverer messageRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecoverer(rabbitTemplate, DLX, DLQ);
    }

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public Queue queue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding bindingReservationRequested() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.requested");
    }

    @Bean
    public Binding binding0() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.confirmed");
    }

    @Bean
    public Binding binding1() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.cancelled");
    }

    @Bean
    public Binding bindingReservationUpdated() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.updated");
    }

    @Bean
    public Binding bindingInvoiceCreated() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.created");
    }

    @Bean
    public Binding bindingInvoiceFailed() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.failed");
    }

    @Bean
    public Binding bindingInvoiceCancelled() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.cancelled");
    }

    @Bean
    public Binding binding2() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.paid");
    }

    @Bean
    public Binding binding3() {
        return BindingBuilder.bind(queue()).to(exchange()).with("payment.completed");
    }

    @Bean
    public Binding binding4() {
        return BindingBuilder.bind(queue()).to(exchange()).with("maintenance.completed");
    }

    @Bean
    public Binding bindingMaintenanceCreated() {
        return BindingBuilder.bind(queue()).to(exchange()).with("maintenance.created");
    }

    @Bean
    public Binding bindingMaintenanceAssigned() {
        return BindingBuilder.bind(queue()).to(exchange()).with("maintenance.assigned");
    }

    /** Tout ce qui se passe dans un séjour partagé : demandes, activités, votes, clôture, annulation… */
    @Bean
    public Binding binding5() {
        return BindingBuilder.bind(queue()).to(exchange()).with("colocation.*");
    }

    /** Hébergement ajouté, modifié ou supprimé : le propriétaire est prévenu. */
    @Bean
    public Binding bindingAccommodation() {
        return BindingBuilder.bind(queue()).to(exchange()).with("accommodation.*");
    }

    @Bean
    public Binding bindingRoomCreated() {
        return BindingBuilder.bind(queue()).to(exchange()).with("room.created");
    }

    @Bean
    public Binding binding6() {
        return BindingBuilder.bind(queue()).to(exchange()).with("user.registered");
    }
}
