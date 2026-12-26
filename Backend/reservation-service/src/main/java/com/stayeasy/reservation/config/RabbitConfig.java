package com.stayeasy.reservation.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String FAILED_QUEUE = "reservation.payment.dlq";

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
        return new Queue("reservation.payment", true);
    }

    /** Messages en échec après les essais prévus (voir application.properties). */
    @Bean
    public Queue failedPaymentQueue() {
        return new Queue(FAILED_QUEUE, true);
    }

    @Bean
    public MessageRecoverer paymentMessageRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecoverer(rabbitTemplate, "", FAILED_QUEUE);
    }

    @Bean
    public Binding binding0() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.paid");
    }

    @Bean
    public Binding binding1() {
        return BindingBuilder.bind(queue()).to(exchange()).with("invoice.failed");
    }
}
