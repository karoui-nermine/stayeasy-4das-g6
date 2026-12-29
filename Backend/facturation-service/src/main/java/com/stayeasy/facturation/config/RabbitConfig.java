package com.stayeasy.facturation.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Configuration de l'exchange topic, de la DLQ et des reprises RabbitMQ
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "stayeasy.events";
    public static final String QUEUE = "facturation.queue";
    public static final String DLX_EXCHANGE = "stayeasy.events.dlx";
    public static final String DLQ = "reservation.confirmed.dlq";

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE);
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DLQ).build();
    }

    @Bean
    public Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange()).with(DLQ);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public Queue queue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DLQ)
                .build();
    }

    /** Partage des factures de groupe, demandé par colocation-service. */
    @Bean
    public Queue groupQueue() {
        return QueueBuilder.durable("facturation.group")
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DLQ)
                .build();
    }

    @Bean
    public Binding bindingGroupBilling() {
        return BindingBuilder.bind(groupQueue()).to(exchange()).with("group-billing.requested");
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
    public Binding bindingReservationUpdated() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.updated");
    }

    @Bean
    public Binding bindingReservationCancelled() {
        return BindingBuilder.bind(queue()).to(exchange()).with("reservation.cancelled");
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory,
            MessageConverter messageConverter) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(messageConverter);
        factory.setDefaultRequeueRejected(false);
        factory.setAdviceChain(
                RetryInterceptorBuilder.stateless()
                        .maxAttempts(3)
                        .backOffOptions(500, 2.0, 5000)
                        .recoverer(new RejectAndDontRequeueRecoverer())
                        .build()
        );
        return factory;
    }
}
