package com.stayeasy.facturation.service;

import com.stayeasy.facturation.dto.InvoiceDashboardResponse;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.StatusShare;
import com.stayeasy.facturation.dto.InvoiceFacts;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.security.IdentityProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.stayeasy.facturation.entity.InvoiceStatus.CANCELLED;
import static com.stayeasy.facturation.entity.InvoiceStatus.ISSUED;
import static com.stayeasy.facturation.entity.InvoiceStatus.PAID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvoiceDashboardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 26);
    private static final LocalDateTime DEC = LocalDateTime.of(2026, 12, 25, 10, 0);

    private static InvoiceFacts invoice(long id, Long reservation, String user, String owner, String name, String email,
                                        InvoiceStatus status, String amount, LocalDateTime createdAt) {
        return new InvoiceFacts(id, "INV-" + id, reservation, user, owner, name, email, status, new BigDecimal(amount), createdAt);
    }

    private static final List<InvoiceFacts> DATA = List.of(
            invoice(1, 1L, "g1", "o1", "Alice", "alice@test.tn", PAID, "300.00", DEC),
            invoice(2, 2L, "g1", "o2", "Alice", "alice@test.tn", ISSUED, "100.00", DEC),
            invoice(3, 3L, "g2", "o1", "Bilel", null, CANCELLED, "50.00", DEC),
            // Saisies à la main par « proprio » : son identifiant n'est pas celui du visiteur.
            invoice(4, null, "proprio", null, "A. test", "Alice@Test.tn ", PAID, "20.00", DEC.minusMonths(2)),
            invoice(5, null, "proprio", null, "Chiraz", null, ISSUED, "80.00", DEC),
            invoice(6, null, "proprio", null, " chiraz", null, PAID, "10.00", DEC),
            invoice(7, null, "proprio", null, " ", null, ISSUED, "5.00", DEC));

    private static InvoiceDashboardResponse build(String visitor, LocalDateTime from) {
        return InvoiceDashboardService.build(DATA, visitor, from, null, TODAY);
    }

    @Test
    void cancelledInvoicesAreNeitherBilledNorUnpaid() {
        var totals = build(null, null).totals();
        assertEquals(new BigDecimal("515.00"), totals.billed());
        assertEquals(new BigDecimal("330.00"), totals.paid());
        assertEquals(new BigDecimal("185.00"), totals.unpaid());
        assertEquals(new BigDecimal("50.00"), totals.cancelled());
        assertEquals(7, totals.invoiceCount());
        assertEquals(3, totals.reservationCount());
        assertEquals(64, totals.paymentRate());
    }

    @Test
    void percentagesAlwaysAddUpTo100() {
        assertEquals(100, build(null, null).byStatus().stream().mapToInt(StatusShare::percent).sum());
        assertArrayEquals(new int[]{34, 33, 33}, InvoiceDashboardService.percentages(new long[]{1, 1, 1}));
        assertArrayEquals(new int[]{0, 0, 0}, InvoiceDashboardService.percentages(new long[]{0, 0, 0}));
    }

    @Test
    void visitorsAreMatchedByIdThenEmailThenName() {
        var visitors = build(null, null).visitors();
        assertEquals(List.of("Alice", "Chiraz", "Sans visiteur", "Bilel"), visitors.stream().map(v -> v.name()).toList());
        assertEquals("id:g1", visitors.get(0).key());
        assertEquals(3, visitors.get(0).invoiceCount());
        assertEquals(2, visitors.get(0).reservationCount());
        assertEquals(2, visitors.get(1).invoiceCount());
        assertFalse(visitors.get(1).key().contains("chiraz"));
    }

    @Test
    void visitorFilterAppliesToEverythingAndListsTheInvoices() {
        var result = build("id:g1", null);
        assertEquals(new BigDecimal("420.00"), result.totals().billed());
        assertEquals(1, result.visitors().size());
        assertEquals(3, result.invoices().size());
        assertTrue(build(null, null).invoices().isEmpty());
        assertEquals(0, build("id:inconnu", null).totals().invoiceCount());
    }

    @Test
    void timelineIsMonthlyByDefaultAndDailyForAShortPeriod() {
        var monthly = build(null, null);
        assertEquals("MONTH", monthly.granularity());
        assertEquals(6, monthly.timeline().size());
        assertEquals(LocalDate.of(2026, 7, 1), monthly.timeline().get(0).start());
        assertEquals(new BigDecimal("495.00"), monthly.timeline().get(5).billed());

        var daily = build(null, LocalDateTime.of(2026, 12, 1, 0, 0));
        assertEquals("DAY", daily.granularity());
        assertEquals(26, daily.timeline().size());
        assertEquals(6, daily.totals().invoiceCount());
        assertEquals(3, build("id:g1", null).totals().invoiceCount());
    }

    @Test
    void emptyPeriodAndEmptyDatabaseGiveZeros() {
        var future = InvoiceDashboardService.build(DATA, null, TODAY.atStartOfDay(), null, TODAY);
        assertEquals(0, future.totals().invoiceCount());
        assertNull(future.totals().paymentRate());
        var empty = InvoiceDashboardService.build(List.of(), null, null, null, TODAY);
        assertEquals(BigDecimal.ZERO, empty.totals().billed());
        assertEquals(6, empty.timeline().size());
        assertTrue(empty.visitors().isEmpty());
    }

    @Test
    void withSecurityAGuestOnlySeesTheirOwnInvoices() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        IdentityProvider identity = mock(IdentityProvider.class);
        when(repository.findAllFacts()).thenReturn(DATA);
        when(identity.isSecurityEnabled()).thenReturn(true);
        when(identity.getCurrentUserId()).thenReturn("g2");
        when(identity.getCurrentUserRole()).thenReturn("VOYAGEUR_ETUDIANT");
        var result = new InvoiceDashboardService(repository, identity).getDashboard("id:g1", null, null);
        assertEquals(List.of("Bilel"), result.visitors().stream().map(v -> v.name()).toList());
    }
}
