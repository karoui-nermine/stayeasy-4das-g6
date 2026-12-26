package com.stayeasy.facturation.dto;

import com.stayeasy.facturation.entity.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Tableau de bord des statistiques. Une facture annulée ne compte ni dans le facturé ni dans l'impayé. */
public record InvoiceDashboardResponse(Totals totals, List<StatusShare> byStatus, String granularity,
                                       List<Period> timeline, List<Visitor> visitors, List<InvoiceItem> invoices) {

    /** paymentRate : encaissé / facturé, en pourcentage ; null si rien n'est facturé. */
    public record Totals(long invoiceCount, long reservationCount, BigDecimal billed, BigDecimal paid,
                         BigDecimal unpaid, BigDecimal cancelled, Integer paymentRate) {
    }

    /** percent : part du nombre de factures ; la somme des parts fait toujours 100. */
    public record StatusShare(InvoiceStatus status, long count, BigDecimal amount, int percent) {
    }

    /** Factures créées dans le mois (MONTH) ou le jour (DAY) qui commence à start. */
    public record Period(LocalDate start, long count, BigDecimal billed, BigDecimal paid) {
    }

    public record Visitor(String key, String name, long reservationCount, long invoiceCount, BigDecimal billed,
                          BigDecimal paid, BigDecimal unpaid, BigDecimal cancelled) {
    }

    /** Factures du visiteur choisi ; liste vide quand aucun visiteur n'est choisi. */
    public record InvoiceItem(Long id, String invoiceNumber, Long reservationId, BigDecimal totalAmount,
                              InvoiceStatus status, LocalDateTime createdAt) {
    }
}
