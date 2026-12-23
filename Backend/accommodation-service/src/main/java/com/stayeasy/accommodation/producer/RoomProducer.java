package com.stayeasy.accommodation.producer;

import com.stayeasy.accommodation.config.RabbitConfig;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class RoomProducer {

    private final RabbitTemplate rabbitTemplate;

    public RoomProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void envoyerNotification(String message) {
        rabbitTemplate.convertAndSend(RabbitConfig.ROOM_QUEUE, message);
        System.out.println("Notification envoyée à RabbitMQ : " + message);
    }
}
