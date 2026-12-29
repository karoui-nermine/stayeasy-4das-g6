package com.stayeasy.facturation.service;

import com.stayeasy.facturation.entity.GroupInvoice;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.repository.GroupInvoiceRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Factures de groupe : partage le total entre les participants et tient colocation-service au courant du statut. */
@Service
public class GroupBillingService {
    private final GroupInvoiceRepository groups;
    private final InvoiceRepository invoices;
    private final EventPublisher events;

    public GroupBillingService(GroupInvoiceRepository groups, InvoiceRepository invoices, EventPublisher events) {
        this.groups = groups;
        this.invoices = invoices;
        this.events = events;
    }

    /** Le groupe est enregistré même si la facture n'existe pas encore : elle sera partagée dès sa création. */
    public void saveGroup(Long reservationId, Long sharedStayId, String organizerId, List<String> memberIds) {
        GroupInvoice group = new GroupInvoice();
        group.setReservationId(reservationId);
        group.setSharedStayId(sharedStayId);
        group.setOrganizerId(organizerId);
        group.setMemberIds(new ArrayList<>(memberIds));
        groups.save(group);
        publish(reservationId);
    }

    /** Chaque facture enregistrée (créée, remisée, payée, annulée) met à jour les parts du groupe. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onInvoiceSaved(Invoice.Saved event) {
        if (event.reservationId() != null) publish(event.reservationId());
    }

    private void publish(Long reservationId) {
        GroupInvoice group = groups.findById(reservationId).orElse(null);
        if (group == null) return;
        Invoice invoice = invoices.findByReservationId(reservationId).orElse(null);
        if (invoice == null) return;
        Map<String, Object> message = new HashMap<>();
        message.put("sharedStayId", group.getSharedStayId());
        message.put("reservationId", reservationId);
        message.put("invoiceId", invoice.getId());
        message.put("invoiceNumber", invoice.getInvoiceNumber());
        message.put("invoiceStatus", invoice.getStatus().name());
        message.put("totalAmount", invoice.getTotalAmount());
        message.put("currency", invoice.getCurrency());
        message.put("shares", split(invoice.getTotalAmount(), group.getOrganizerId(), group.getMemberIds()));
        events.publishSafely("group-billing.updated", message);
    }

    /** Parts égales arrondies au centime inférieur ; l'organisateur prend le reste, donc la somme est toujours exacte. */
    static Map<String, BigDecimal> split(BigDecimal total, String organizerId, List<String> memberIds) {
        BigDecimal share = total.divide(BigDecimal.valueOf(memberIds.size()), 2, RoundingMode.DOWN);
        Map<String, BigDecimal> shares = new LinkedHashMap<>();
        memberIds.forEach(id -> shares.put(id, share));
        shares.put(organizerId, total.subtract(share.multiply(BigDecimal.valueOf(memberIds.size() - 1L))));
        return shares;
    }
}
