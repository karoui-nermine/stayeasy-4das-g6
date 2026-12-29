package com.stayeasy.facturation.service;

import com.stayeasy.facturation.entity.GroupInvoice;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.repository.GroupInvoiceRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Partage d'une facture entre les participants d'un séjour. */
class GroupBillingServiceTest {
    private final GroupInvoiceRepository groups = mock(GroupInvoiceRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final EventPublisher events = mock(EventPublisher.class);
    private final GroupBillingService service = new GroupBillingService(groups, invoices, events);

    @Test
    void sharesAlwaysAddUpToTheTotal() {
        assertEquals(Map.of("1", new BigDecimal("33.34"), "7", new BigDecimal("33.33"), "8", new BigDecimal("33.33")),
                GroupBillingService.split(new BigDecimal("100.00"), "1", List.of("1", "7", "8")));
    }

    @Test
    void aPaidInvoiceTellsTheGroup() {
        GroupInvoice group = new GroupInvoice();
        group.setReservationId(9L); group.setSharedStayId(5L); group.setOrganizerId("1"); group.setMemberIds(List.of("1", "7"));
        Invoice invoice = new Invoice();
        invoice.setStatus(InvoiceStatus.PAID); invoice.setTotalAmount(new BigDecimal("80.00"));
        when(groups.findById(9L)).thenReturn(Optional.of(group));
        when(invoices.findByReservationId(9L)).thenReturn(Optional.of(invoice));

        service.onInvoiceSaved(new Invoice.Saved(9L));

        verify(events).publishSafely(eq("group-billing.updated"),
                argThat(m -> "PAID".equals(m.get("invoiceStatus")) && Map.of("1", new BigDecimal("40.00"), "7", new BigDecimal("40.00")).equals(m.get("shares"))));
    }

    @Test
    void anInvoiceWithoutGroupTellsNobody() {
        when(groups.findById(9L)).thenReturn(Optional.empty());
        service.onInvoiceSaved(new Invoice.Saved(9L));
        verifyNoInteractions(events);
    }
}
