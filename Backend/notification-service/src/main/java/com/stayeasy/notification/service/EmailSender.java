package com.stayeasy.notification.service;

import com.stayeasy.notification.entity.Notification;

/** Contrat d'envoi d'une notification (email / in-app). */
public interface EmailSender {
    SendResult send(Notification notification);
}
