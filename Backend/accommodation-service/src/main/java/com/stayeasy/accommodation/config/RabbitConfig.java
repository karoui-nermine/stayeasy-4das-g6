package com.stayeasy.accommodation.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String QUEUE = "accommodation.reservation";
    public static final String ROOM_QUEUE = "roomQueue";

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public Queue roomQueue() {
        return new Queue(ROOM_QUEUE, true);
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
