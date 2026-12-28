package com.stayeasy.notification;

import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.service.SendResult;
import com.stayeasy.notification.service.SmtpEmailSender;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SmtpEmailSenderTest {

    private final JavaMailSender mail = mock(JavaMailSender.class);

    private Notification notification(String channel, String email) {
        when(mail.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        Notification n = new Notification();
        n.setChannel(channel);
        n.setRecipientEmail(email);
        n.setTitle("Paiement confirmé");
        n.setMessage("Votre facture est disponible.");
        return n;
    }

    @Test
    void envoieLEmailAuDestinataire() throws Exception {
        assertTrue(new SmtpEmailSender(mail, "site@test.local", "").send(notification("EMAIL", "a@test.local")).success());
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail).send(sent.capture());
        assertEquals("a@test.local", sent.getValue().getAllRecipients()[0].toString());
        assertEquals("StayEasy - Paiement confirmé", sent.getValue().getSubject());
    }

    @Test
    void adresseDeTestRemplaceLeDestinataire() throws Exception {
        new SmtpEmailSender(mail, "", "moi@test.local").send(notification("EMAIL", "a@test.local"));
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail).send(sent.capture());
        assertEquals("moi@test.local", sent.getValue().getAllRecipients()[0].toString());
    }

    @Test
    void inAppNEnvoieAucunEmailEtUneErreurSmtpEstSignalee() {
        SmtpEmailSender sender = new SmtpEmailSender(mail, "", "");
        assertTrue(sender.send(notification("IN_APP", null)).success());
        verify(mail, never()).send(any(MimeMessage.class));
        doThrow(new MailSendException("panne")).when(mail).send(any(MimeMessage.class));
        assertFalse(sender.send(notification("EMAIL", "a@test.local")).success());
        doThrow(new MailAuthenticationException("refus")).when(mail).send(any(MimeMessage.class));
        SendResult refused = sender.send(notification("EMAIL", "a@test.local"));
        assertTrue(refused.errorMessage().contains("MAIL_PASSWORD"));
    }
}
