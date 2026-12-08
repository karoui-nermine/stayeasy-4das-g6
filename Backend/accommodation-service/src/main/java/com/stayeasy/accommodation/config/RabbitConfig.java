package com.stayeasy.accommodation.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";   // identique à reservation
    public static final String QUEUE = "accommodation.reservation";

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public Queue accommodationQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding accommodationBinding() {
        return BindingBuilder.bind(accommodationQueue()).to(exchange()).with("reservation.requested");
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}