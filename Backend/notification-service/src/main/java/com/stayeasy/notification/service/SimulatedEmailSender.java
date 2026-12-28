package com.stayeasy.notification.service;

import com.stayeasy.notification.entity.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Implémentation simulée d'envoi de notification pour l'environnement local et la démo. */
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "false", matchIfMissing = true)
public class SimulatedEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SimulatedEmailSender.class);

    @Override
    public SendResult send(Notification notification) {
        if ("EMAIL".equalsIgnoreCase(notification.getChannel())
                && (notification.getRecipientEmail() == null || notification.getRecipientEmail().isBlank())) {
            return SendResult.fail("Adresse email du destinataire manquante");
        }
        log.info("[SIMULATED SEND] id={} channel={} recipient={} email={} title=\"{}\" message=\"{}\"",
                notification.getId(),
                notification.getChannel(),
                notification.getRecipientId(),
                notification.getRecipientEmail(),
                notification.getTitle(),
                notification.getMessage());
        return SendResult.ok();
    }
}
