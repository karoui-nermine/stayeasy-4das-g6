package com.stayeasy.facturation.service;

import com.rabbitmq.client.GetResponse;
import com.stayeasy.facturation.config.RabbitConfig;
import com.stayeasy.facturation.exception.ForbiddenException;
import com.stayeasy.facturation.security.IdentityProvider;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Consultation et rejeu des messages en erreur dans la DLQ RabbitMQ. */
@Service
public class DeadLetterService {

    private final RabbitTemplate rabbitTemplate;
    private final IdentityProvider identityProvider;

    public DeadLetterService(RabbitTemplate rabbitTemplate, IdentityProvider identityProvider) {
        this.rabbitTemplate = rabbitTemplate;
        this.identityProvider = identityProvider;
    }

    public Map<String, Object> getDeadLetters() {
        checkAdminOrOwner();
        List<String> previews = new ArrayList<>();
        rabbitTemplate.execute(channel -> {
            List<Long> deliveryTags = new ArrayList<>();
            GetResponse resp;
            while ((resp = channel.basicGet(RabbitConfig.DLQ, false)) != null) {
                deliveryTags.add(resp.getEnvelope().getDeliveryTag());
                if (previews.size() < 20) {
                    previews.add(new String(resp.getBody(), StandardCharsets.UTF_8));
                }
            }
            for (Long tag : deliveryTags) {
                channel.basicNack(tag, false, true);
            }
            return null;
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("queue", RabbitConfig.DLQ);
        result.put("count", previews.size());
        result.put("messages", previews);
        return result;
    }

    public Map<String, Object> requeueDeadLetters() {
        checkAdminOrOwner();
        int requeued = rabbitTemplate.execute(channel -> {
            int count = 0;
            GetResponse resp;
            while ((resp = channel.basicGet(RabbitConfig.DLQ, false)) != null) {
                MessageProperties props = new MessageProperties();
                props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                Message msg = new Message(resp.getBody(), props);
                rabbitTemplate.send(RabbitConfig.EXCHANGE, "reservation.confirmed", msg);
                channel.basicAck(resp.getEnvelope().getDeliveryTag(), false);
                count++;
            }
            return count;
        });
        return Map.of("queue", RabbitConfig.DLQ, "requeued", requeued);
    }

    private void checkAdminOrOwner() {
        if (!identityProvider.isSecurityEnabled()) return;
        String userId = identityProvider.getCurrentUserId();
        String role = identityProvider.getCurrentUserRole();
        if (userId == null || userId.isBlank() || role == null
                || (!"PROPRIETAIRE".equals(role) && !"ADMIN".equals(role))) {
            throw new ForbiddenException("Accès refusé : réservé au propriétaire ou à l'administrateur");
        }
    }
}
