package com.stayeasy.facturation.service;

import com.stayeasy.facturation.entity.Invoice;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

/** Service d'envoi d'emails de facturation (annulation automatique et test SMTP). */
@Service
public class InvoiceMailService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceMailService.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JavaMailSender mailSender;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final String testRecipient;

    public InvoiceMailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                              @Value("${app.mail.enabled:false}") boolean mailEnabled,
                              @Value("${app.mail.from:}") String fromAddress,
                              @Value("${app.mail.test-recipient:}") String testRecipient) {
        this.mailSender = mailSenderProvider.getIfAvailable();
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.testRecipient = testRecipient;
    }

    /** Indique si l'envoi réel d'emails est activé (app.mail.enabled). */
    public boolean isEnabled() {
        return mailEnabled;
    }

    /** Envoie l'email d'annulation pour impayé. Retourne true si l'envoi a réussi, false sinon. */
    public boolean sendCancellationEmail(Invoice invoice) {
        if (invoice.getCustomerEmail() == null || invoice.getCustomerEmail().isBlank()) {
            log.info("Aucun customer_email pour la facture {} : email d'annulation ignoré", invoice.getInvoiceNumber());
            return false;
        }
        String realRecipient = invoice.getCustomerEmail().trim();
        String target = resolveTarget(realRecipient);
        String subject = buildSubject("StayEasy - Annulation de votre facture " + invoice.getInvoiceNumber(), realRecipient);

        String dueStr = invoice.getDueDate() != null ? invoice.getDueDate().format(DATE_FMT) : "-";
        String textBody = "Bonjour " + (invoice.getCustomerName() != null ? invoice.getCustomerName() : "") + ",\n\n"
                + "Votre facture " + invoice.getInvoiceNumber() + " d'un montant de "
                + invoice.getTotalAmount() + " " + invoice.getCurrency()
                + " (échéance : " + dueStr + ") a été annulée.\n"
                + "Motif : non payée dans le délai imparti.\n\n"
                + "Vous pouvez refaire une réservation sur StayEasy ou contacter le propriétaire si besoin.\n\n"
                + "Cordialement,\nL'équipe StayEasy";

        String htmlBody = "<html><body>"
                + "<p>Bonjour <strong>" + escapeHtml(invoice.getCustomerName() != null ? invoice.getCustomerName() : "") + "</strong>,</p>"
                + "<p>Votre facture <strong>" + escapeHtml(invoice.getInvoiceNumber()) + "</strong> d'un montant de "
                + "<strong>" + invoice.getTotalAmount() + " " + escapeHtml(invoice.getCurrency()) + "</strong> "
                + "(échéance : " + dueStr + ") a été <strong>annulée</strong>.</p>"
                + "<p><strong>Motif :</strong> non payée dans le délai imparti.</p>"
                + "<p>Vous pouvez refaire une réservation sur StayEasy ou contacter le propriétaire si besoin.</p>"
                + "<p>Cordialement,<br/>L'équipe StayEasy</p>"
                + "</body></html>";

        if (!mailEnabled) {
            log.info("[MAIL DÉSACTIVÉ] Email d'annulation simulé pour facture {} vers {}", invoice.getInvoiceNumber(), target);
            return false;
        }
        if (mailSender == null) {
            log.warn("JavaMailSender indisponible : impossible d'envoyer l'email d'annulation pour {}", invoice.getInvoiceNumber());
            return false;
        }
        return sendHtmlAndText(target, subject, textBody, htmlBody);
    }

    /** Envoie un email de test pour vérifier la configuration SMTP. */
    public String sendTestMail(String to) {
        String target = resolveTarget(to);
        String subject = buildSubject("StayEasy - Test de configuration SMTP", to);
        String textBody = "Ceci est un email de test envoyé par facturation-service (StayEasy).";
        String htmlBody = "<html><body><p>Ceci est un <strong>email de test</strong> envoyé par <code>facturation-service</code> (StayEasy).</p></body></html>";

        if (!mailEnabled) {
            log.info("[MAIL DÉSACTIVÉ] Email de test simulé vers {}", target);
            return "SIMULATED (app.mail.enabled=false) -> " + target;
        }
        if (mailSender == null) {
            throw new IllegalStateException("JavaMailSender non configuré");
        }
        boolean ok = sendHtmlAndText(target, subject, textBody, htmlBody);
        if (!ok) {
            throw new IllegalStateException("Échec de l'envoi de l'email de test vers " + target);
        }
        return "SENT -> " + target;
    }

    private boolean sendHtmlAndText(String to, String subject, String textBody, String htmlBody) {
        try {
            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
            if (fromAddress != null && !fromAddress.isBlank()) {
                helper.setFrom(fromAddress.trim());
            }
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);
            mailSender.send(msg);
            log.info("Email envoyé avec succès à {}", to);
            return true;
        } catch (Exception e) {
            log.warn("Échec d'envoi d'email à {} : {}", to, e.getMessage());
            return false;
        }
    }

    private String resolveTarget(String realRecipient) {
        if (testRecipient != null && !testRecipient.isBlank()) {
            return testRecipient.trim();
        }
        return realRecipient.trim();
    }

    private String buildSubject(String baseSubject, String realRecipient) {
        if (testRecipient != null && !testRecipient.isBlank()) {
            return baseSubject + " [Destinataire réel : " + realRecipient + "]";
        }
        return baseSubject;
    }

    private String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
