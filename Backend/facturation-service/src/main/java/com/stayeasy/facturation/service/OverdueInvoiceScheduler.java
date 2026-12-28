package com.stayeasy.facturation.service;

import com.stayeasy.facturation.dto.OverdueCheckSummary;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job planifié qui annule les factures ISSUED échues et envoie les emails d'annulation. */
@Component
public class OverdueInvoiceScheduler {

    private final InvoiceService invoiceService;

    public OverdueInvoiceScheduler(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    /** @Scheduled seul ne comprend pas « 5m » (écriture du fichier .env) : la durée est convertie, « PT5M » marche aussi. */
    @Scheduled(fixedDelayString = "#{T(org.springframework.boot.convert.DurationStyle)"
            + ".detectAndParse('${app.invoice.overdue-check-interval:PT5M}').toMillis()}")
    public void run() {
        invoiceService.runOverdueCheckInternal();
    }

    public OverdueCheckSummary runNow() {
        return invoiceService.runOverdueCheck();
    }
}
