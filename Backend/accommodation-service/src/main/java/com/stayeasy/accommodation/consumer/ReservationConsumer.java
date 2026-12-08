package com.stayeasy.accommodation.consumer;

import com.stayeasy.accommodation.config.RabbitConfig;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class ReservationConsumer {

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onReservationRequested(Map<String, Object> event) {
        System.out.println(">>> Événement reçu depuis RabbitMQ : " + event);
    }
}