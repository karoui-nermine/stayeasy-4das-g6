package com.stayeasy.notification.service;

import com.stayeasy.notification.entity.Notification;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Envoi réel des notifications par SMTP, activé par app.mail.enabled=true. */
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final JavaMailSender mailSender;
    private final String from;
    private final String testRecipient;

    public SmtpEmailSender(JavaMailSender mailSender,
                           @Value("${app.mail.from:}") String from,
                           @Value("${app.mail.test-recipient:}") String testRecipient) {
        this.mailSender = mailSender;
        this.from = from.trim();
        this.testRecipient = testRecipient.trim();
    }

    @Override
    public SendResult send(Notification n) {
        if (!"EMAIL".equalsIgnoreCase(n.getChannel())) {
            return SendResult.ok(); // IN_APP : visible sur le site, aucun email à envoyer
        }
        String recipient = n.getRecipientEmail();
        if (recipient == null || recipient.isBlank()) {
            return SendResult.fail("Adresse email du destinataire manquante");
        }
        try {
            MimeMessage mail = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mail, true, "UTF-8");
            if (!from.isBlank()) {
                helper.setFrom(from, "StayEasy");
            }
            helper.setTo(testRecipient.isBlank() ? recipient.trim() : testRecipient);
            helper.setSubject("StayEasy - " + n.getTitle()
                    + (testRecipient.isBlank() ? "" : " [pour " + recipient + "]"));
            helper.setText(n.getMessage() + "\n\nL'équipe StayEasy", html(n));
            mailSender.send(mail);
            log.info("Email envoyé : notification={} type={}", n.getId(), n.getType());
            return SendResult.ok();
        } catch (MailAuthenticationException e) {
            log.warn("Connexion au serveur email refusée : {}", e.getMessage());
            return SendResult.fail("Connexion email refusée : vérifier MAIL_USERNAME et MAIL_PASSWORD");
        } catch (Exception e) {
            log.warn("Échec d'envoi de l'email de la notification {} : {}", n.getId(), e.getMessage());
            return SendResult.fail("Échec de l'envoi de l'email (serveur SMTP)");
        }
    }

    private static String html(Notification n) {
        return "<div style=\"font-family:Arial,sans-serif;max-width:520px;margin:auto;border:1px solid #e6dfec;border-radius:16px;overflow:hidden\">"
                + "<div style=\"background:#4a2766;color:#fff;padding:20px 26px;font-size:20px;font-weight:bold\">StayEasy</div>"
                + "<div style=\"padding:26px;color:#3b3145\"><h2 style=\"margin:0 0 12px;color:#4a2766\">" + HtmlUtils.htmlEscape(n.getTitle(), "UTF-8") + "</h2>"
                + "<p style=\"line-height:1.6\">" + HtmlUtils.htmlEscape(n.getMessage(), "UTF-8") + "</p>"
                + "<p style=\"color:#857a90;font-size:13px\">L'équipe StayEasy</p></div></div>";
    }
}
