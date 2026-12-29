package com.stayeasy.colocation.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String QUEUE = "colocation.queue";
    public static final String BILLING_UPDATED = "group-billing.updated";

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    /** Statut des réservations de groupe et factures partagées entre les participants. */
    @Bean
    public Queue queue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Declarables bindings() {
        return new Declarables(
                BindingBuilder.bind(queue()).to(exchange()).with("reservation.confirmed"),
                BindingBuilder.bind(queue()).to(exchange()).with("reservation.cancelled"),
                BindingBuilder.bind(queue()).to(exchange()).with(BILLING_UPDATED));
    }
}
