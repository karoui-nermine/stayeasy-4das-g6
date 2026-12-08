package com.stayeasy.facturation.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Configuration de l'exchange topic et des bindings RabbitMQ
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String QUEUE = "facturation.queue";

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
    public Binding bindingReservationConfirmed() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.confirmed");
    }

    @Bean
    public Binding bindingReservationRequested() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.requested");
    }

    @Bean
    public Binding bindingReservationCancelled() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.cancelled");
    }
}
