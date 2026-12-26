package com.stayeasy.facturation;

import com.stayeasy.facturation.client.CustomerDirectory;
import com.stayeasy.facturation.client.ReservationGateway;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.entity.LineType;
import com.stayeasy.facturation.exception.*;
import com.stayeasy.facturation.listener.ReservationListener;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.payment.MollieClient;
import com.stayeasy.facturation.payment.PaymentGateway;
import com.stayeasy.facturation.repository.InvoiceLineRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.security.IdentityProvider;
import com.stayeasy.facturation.service.EventPublisher;
import com.stayeasy.facturation.service.InvoiceMailService;
import com.stayeasy.facturation.service.InvoiceNumberGenerator;
import com.stayeasy.facturation.service.InvoicePdfService;
import com.stayeasy.facturation.service.InvoiceService;
import com.stayeasy.facturation.service.PromoCodeService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    @Mock
    private InvoiceRepository repository;
    @Mock
    private InvoiceLineRepository lineRepository;
    @Mock
    private EventPublisher events;
    @Mock
    private ReservationGateway reservationGateway;
    @Mock
    private InvoiceNumberGenerator numberGenerator;
    @Mock
    private IdentityProvider identityProvider;
    @Mock
    private PaymentGateway paymentGateway;
    @Mock
    private InvoiceMailService mailService;
    @Mock
    private CustomerDirectory customerDirectory;

    private InvoiceService service;

    @BeforeEach
    void setUp() {
        lenient().when(identityProvider.isSecurityEnabled()).thenReturn(false);
        lenient().when(numberGenerator.nextNumber()).thenReturn("INV-2026-0001");
        service = new InvoiceService(
                repository,
                lineRepository,
                new InvoiceMapper(),
                events,
                reservationGateway,
                numberGenerator,
                identityProvider,
                paymentGateway,
                mailService,
                customerDirectory,
                mock(PromoCodeService.class),
                new BigDecimal("0.19"),
                new BigDecimal("0.10"),
                BigDecimal.ZERO,
                Duration.ofHours(48),
                7,
                2,
                "TND",
                "EUR",
                new BigDecimal("0.30")
        );
    }

    @Test
    void createManualInvoiceComputesFeeTaxDiscountAndTotalWithoutDoubleCounting() {
        InvoiceCreateRequest req = new InvoiceCreateRequest();
        req.setUserId("u1");
        req.setOwnerId("o1");
        req.setCustomerName("Lina");
        req.setDiscountPercent(new BigDecimal("10")); // 10% de 220 = 22.00
        InvoiceLineRequest l1 = new InvoiceLineRequest();
        l1.setDescription("Nuitées");
        l1.setQuantity(2);
        l1.setUnitPrice(new BigDecimal("100.00"));
        req.setLines(List.of(l1));

        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse res = service.create(req);
        // ITEM=200.00, FEE=20.00 -> subtotal=220.00, discount=22.00, taxable=198.00, TAX=37.62, total=235.62
        assertEquals(new BigDecimal("220.00"), res.getSubtotal());
        assertEquals(new BigDecimal("22.00"), res.getDiscountAmount());
        assertEquals(new BigDecimal("37.62"), res.getTaxAmount());
        assertEquals(new BigDecimal("235.62"), res.getTotalAmount());
        assertEquals(3, res.getLines().size());
        assertTrue(res.getLines().stream().anyMatch(l -> l.getLineType() == LineType.FEE));
        assertTrue(res.getLines().stream().anyMatch(l -> l.getLineType() == LineType.TAX));
    }

    @Test
    void validationsRejectInvalidCurrencyMaxLinesAndDuplicateItem() {
        InvoiceCreateRequest badCurrency = new InvoiceCreateRequest();
        badCurrency.setUserId("u1");
        badCurrency.setCustomerName("Lina");
        badCurrency.setCurrency("EUR");
        assertThrows(BadRequestException.class, () -> service.create(badCurrency));

        InvoiceCreateRequest tooManyLines = new InvoiceCreateRequest();
        tooManyLines.setUserId("u1");
        tooManyLines.setCustomerName("Lina");
        InvoiceLineRequest l1 = new InvoiceLineRequest();
        l1.setDescription("A");
        l1.setQuantity(1);
        l1.setUnitPrice(new BigDecimal("10"));
        InvoiceLineRequest l2 = new InvoiceLineRequest();
        l2.setDescription("B");
        l2.setQuantity(1);
        l2.setUnitPrice(new BigDecimal("20"));
        InvoiceLineRequest l3 = new InvoiceLineRequest();
        l3.setDescription("C");
        l3.setQuantity(1);
        l3.setUnitPrice(new BigDecimal("30"));
        tooManyLines.setLines(List.of(l1, l2, l3));
        assertThrows(BadRequestException.class, () -> service.create(tooManyLines));

        InvoiceCreateRequest dupItem = new InvoiceCreateRequest();
        dupItem.setUserId("u1");
        dupItem.setCustomerName("Lina");
        InvoiceLineRequest d1 = new InvoiceLineRequest();
        d1.setDescription("Nuitée");
        d1.setQuantity(1);
        d1.setUnitPrice(new BigDecimal("50.00"));
        InvoiceLineRequest d2 = new InvoiceLineRequest();
        d2.setDescription(" nuitée ");
        d2.setQuantity(2);
        d2.setUnitPrice(new BigDecimal("50"));
        dupItem.setLines(List.of(d1, d2));
        assertThrows(ConflictException.class, () -> service.create(dupItem));
    }

    @Test
    void duplicateAndMarkSentWorkAsExpected() {
        Invoice source = new Invoice();
        source.setId(5L);
        source.setInvoiceNumber("INV-2026-0005");
        source.setUserId("u1");
        source.setOwnerId("o1");
        source.setCustomerName("Lina");
        source.setReservationId(99L);
        source.setStatus(InvoiceStatus.PAID);
        com.stayeasy.facturation.entity.InvoiceLine item = new com.stayeasy.facturation.entity.InvoiceLine();
        item.setLineType(LineType.ITEM);
        item.setDescription("Séjour");
        item.setQuantity(1);
        item.setUnitPrice(new BigDecimal("100.00"));
        source.getLines().add(item);

        when(repository.findById(5L)).thenReturn(Optional.of(source));
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse dup = service.duplicate(5L);
        assertEquals(InvoiceStatus.ISSUED, dup.getStatus());
        assertNull(dup.getReservationId());
        assertEquals(3, dup.getLines().size());

        InvoiceResponse sent = service.markSent(5L);
        assertNotNull(sent.getSentAt());

        source.setStatus(InvoiceStatus.CANCELLED);
        assertThrows(ConflictException.class, () -> service.markSent(5L));
    }

    @Test
    void pdfServiceGeneratesValidPdfWithStatusMention() {
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("INV-2026-0099");
        inv.setCustomerName("Lina");
        inv.setStatus(InvoiceStatus.PAID);
        inv.setCurrency("TND");
        inv.setSubtotal(new BigDecimal("100.00"));
        inv.setDiscountAmount(BigDecimal.ZERO);
        inv.setTaxAmount(new BigDecimal("19.00"));
        inv.setTotalAmount(new BigDecimal("119.00"));

        byte[] pdf = new InvoicePdfService().generate(inv);
        assertTrue(pdf.length > 500);
        assertTrue(new String(pdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
    }

    @Test
    void invalidRabbitMessageGoesStraightToDlqWithoutRetry() {
        ReservationListener listener = new ReservationListener(service);
        assertThrows(AmqpRejectAndDontRequeueException.class,
                () -> listener.on(Map.of("userId", "u1"), "reservation.confirmed"));
        assertThrows(AmqpRejectAndDontRequeueException.class,
                () -> listener.on(Map.of("reservationId", 1), "reservation.confirmed"));
    }

    @Test
    void feignHandles404And503AndCreatesMultiLineInvoice() {
        ReservationDto dto = new ReservationDto();
        dto.setId(10L);
        dto.setRoomId(101L);
        dto.setRoomLabel("Studio S+1");
        dto.setUserId("u10");
        dto.setGuestName("Karim");
        dto.setCheckIn(LocalDate.of(2026, 12, 15));
        dto.setCheckOut(LocalDate.of(2026, 12, 18));
        dto.setNights(3L);
        dto.setNightlyPrice(new BigDecimal("120.00"));
        dto.setTotalAmount(new BigDecimal("385.00"));

        when(repository.existsByReservationId(10L)).thenReturn(false);
        when(reservationGateway.getReservation(10L)).thenReturn(dto);
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceResponse res = service.createFromReservation(10L);
        assertTrue(res.getSubtotal().compareTo(new BigDecimal("385.00")) > 0);
        assertEquals(4, res.getLines().size()); // 2 ITEM + 1 FEE + 1 TAX

        when(repository.existsByReservationId(999L)).thenReturn(false);
        when(reservationGateway.getReservation(999L)).thenThrow(new ResourceNotFoundException("Not found"));
        assertThrows(ResourceNotFoundException.class, () -> service.createFromReservation(999L));

        when(repository.existsByReservationId(20L)).thenReturn(false);
        when(reservationGateway.getReservation(20L)).thenThrow(new ServiceUnavailableException("Unavailable"));
        assertThrows(ServiceUnavailableException.class, () -> service.createFromReservation(20L));
    }

    @Test
    void rabbitReservationConfirmedIsIdempotentAndPublishesInvoiceCreated() {
        Map<String, Object> msg = Map.of(
                "reservationId", 50,
                "userId", "u50",
                "totalPrice", 300.00,
                "roomId", 101,
                "startDate", "2026-12-20",
                "endDate", "2026-12-23"
        );

        when(repository.existsByReservationId(50L)).thenReturn(false).thenReturn(true);
        when(repository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice i = inv.getArgument(0);
            i.setId(77L);
            return i;
        });

        service.onReservationConfirmed(50L, msg);
        service.onReservationConfirmed(50L, msg);

        verify(repository, times(1)).save(any(Invoice.class));
        verify(events, times(1)).publish(eq("invoice.created"), any());
    }

    @Test
    void securityRulesEnforce403ForWrongOwnerAndGuestWrite() {
        when(identityProvider.isSecurityEnabled()).thenReturn(true);
        when(identityProvider.getCurrentUserId()).thenReturn("guest-1");
        when(identityProvider.getCurrentUserRole()).thenReturn("VOYAGEUR_ETUDIANT");

        InvoiceCreateRequest req = new InvoiceCreateRequest();
        req.setUserId("guest-1");
        req.setCustomerName("Guest");
        assertThrows(ForbiddenException.class, () -> service.create(req));

        Invoice otherInvoice = new Invoice();
        otherInvoice.setId(9L);
        otherInvoice.setUserId("guest-2");
        otherInvoice.setOwnerId("owner-1");
        when(repository.findById(9L)).thenReturn(Optional.of(otherInvoice));
        assertThrows(ForbiddenException.class, () -> service.findById(9L));
    }

    @Test
    void molliePayOnlineWebhookAndLiveKeyRejectionWorkCorrectly() {
        assertThrows(IllegalStateException.class,
                () -> new MollieClient("live_12345", "https://api.mollie.com/v2", "http://localhost:3000", ""));

        Invoice inv = new Invoice();
        inv.setId(20L);
        inv.setInvoiceNumber("INV-2026-0020");
        inv.setCurrency("TND");
        inv.setTotalAmount(new BigDecimal("100.00")); // 100 * 0.30 = 30.00 EUR
        inv.setStatus(InvoiceStatus.ISSUED);

        when(repository.findById(20L)).thenReturn(Optional.of(inv));
        when(paymentGateway.createPayment(eq("INV-2026-0020"), eq(new BigDecimal("30.00")), eq("EUR"), any()))
                .thenReturn(new PaymentGateway.CreatePaymentResult("tr_test_1", "https://www.mollie.com/checkout/test/1"));
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));

        OnlinePaymentResponse online = service.payOnline(20L);
        assertEquals("tr_test_1", online.getPaymentId());
        assertEquals("https://www.mollie.com/checkout/test/1", online.getCheckoutUrl());

        when(repository.findByGatewayPaymentRef("tr_test_1")).thenReturn(Optional.of(inv));
        when(paymentGateway.getPayment("tr_test_1")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_test_1", "open", "EUR", new BigDecimal("30.00"), "INV-2026-0020"));
        service.handleMollieWebhook("tr_test_1");
        assertEquals(InvoiceStatus.ISSUED, inv.getStatus());

        when(paymentGateway.getPayment("tr_test_1")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_test_1", "paid", "EUR", new BigDecimal("30.00"), "INV-2026-0020"));
        service.handleMollieWebhook("tr_test_1");
        assertEquals(InvoiceStatus.PAID, inv.getStatus());
        assertEquals("tr_test_1", inv.getPaymentRef());
        assertNotNull(inv.getPaidAt());

        assertThrows(ConflictException.class, () -> service.payOnline(20L));
    }

    @Test
    void overdueCheckCancelsUnpaidSendsOneEmailAndHandlesMolliePaidOrUnavailable() {
        Invoice overdueUnpaid = new Invoice();
        overdueUnpaid.setId(30L);
        overdueUnpaid.setInvoiceNumber("INV-2026-0030");
        overdueUnpaid.setStatus(InvoiceStatus.ISSUED);
        overdueUnpaid.setDueDate(LocalDateTime.now().minusMinutes(5));
        overdueUnpaid.setCustomerEmail("client@example.com");
        overdueUnpaid.setTotalAmount(new BigDecimal("100.00"));

        Invoice overduePaidOnMollie = new Invoice();
        overduePaidOnMollie.setId(31L);
        overduePaidOnMollie.setInvoiceNumber("INV-2026-0031");
        overduePaidOnMollie.setStatus(InvoiceStatus.ISSUED);
        overduePaidOnMollie.setDueDate(LocalDateTime.now().minusMinutes(5));
        overduePaidOnMollie.setGatewayPaymentRef("tr_paid_31");
        overduePaidOnMollie.setCurrency("TND");
        overduePaidOnMollie.setTotalAmount(new BigDecimal("100.00"));

        Invoice overdueMollieDown = new Invoice();
        overdueMollieDown.setId(32L);
        overdueMollieDown.setInvoiceNumber("INV-2026-0032");
        overdueMollieDown.setStatus(InvoiceStatus.ISSUED);
        overdueMollieDown.setDueDate(LocalDateTime.now().minusMinutes(5));
        overdueMollieDown.setGatewayPaymentRef("tr_down_32");

        when(repository.findByStatusAndDueDateBefore(eq(InvoiceStatus.ISSUED), any()))
                .thenReturn(List.of(overdueUnpaid, overduePaidOnMollie, overdueMollieDown));
        when(repository.findCancelledPendingEmail()).thenReturn(List.of());
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentGateway.getPayment("tr_paid_31")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_paid_31", "paid", "EUR", new BigDecimal("30.00"), "INV-2026-0031"));
        when(paymentGateway.getPayment("tr_down_32")).thenThrow(new ServiceUnavailableException("Mollie down"));
        when(mailService.isEnabled()).thenReturn(true);
        when(mailService.sendCancellationEmail(overdueUnpaid)).thenReturn(true);

        OverdueCheckSummary summary = service.runOverdueCheck();
        assertEquals(1, summary.getCancelledCount());
        assertEquals(1, summary.getPaidDetectedCount());
        assertEquals(1, summary.getEmailsSentCount());
        assertEquals(1, summary.getErrorCount());

        assertEquals(InvoiceStatus.CANCELLED, overdueUnpaid.getStatus());
        assertEquals("NON_PAYEE", overdueUnpaid.getCancelReason());
        assertNotNull(overdueUnpaid.getCancellationMailSentAt());
        assertEquals(InvoiceStatus.PAID, overduePaidOnMollie.getStatus());
        assertEquals(InvoiceStatus.ISSUED, overdueMollieDown.getStatus());
    }

    @Test
    void mailServiceRedirectsToTestRecipientAndRespectsDisabledFlag() throws Exception {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);

        InvoiceMailService disabledMail = new InvoiceMailService(provider, false, "no-reply@stayeasy.tn", "");
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("INV-2026-0040");
        inv.setCustomerEmail("real@client.tn");
        inv.setTotalAmount(new BigDecimal("50.00"));
        assertFalse(disabledMail.sendCancellationEmail(inv));
        verify(sender, never()).send(any(MimeMessage.class));

        InvoiceMailService testRedirectMail = new InvoiceMailService(provider, true, "no-reply@stayeasy.tn", "dev@stayeasy.tn");
        assertTrue(testRedirectMail.sendCancellationEmail(inv));
        verify(sender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void duplicateKeepsCustomerEmail() {
        Invoice source = new Invoice();
        source.setId(50L);
        source.setInvoiceNumber("INV-2026-0050");
        source.setCustomerName("Lina");
        source.setCustomerEmail("client@example.com");
        source.setCurrency("TND");
        source.setStatus(InvoiceStatus.PAID);
        when(repository.findById(50L)).thenReturn(Optional.of(source));
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));

        assertEquals("client@example.com", service.duplicate(50L).getCustomerEmail());
    }

    @Test
    void disabledMailDoesNotConsumeAttempts() {
        Invoice pending = cancelledPendingMail();
        when(repository.findByStatusAndDueDateBefore(eq(InvoiceStatus.ISSUED), any(LocalDateTime.class))).thenReturn(List.of());
        when(repository.findCancelledPendingEmail()).thenReturn(List.of(pending));
        when(mailService.isEnabled()).thenReturn(false);

        assertEquals(0, service.runOverdueCheck().getEmailsSentCount());
        assertEquals(0, pending.getCancellationMailAttempts());
        verify(mailService, never()).sendCancellationEmail(any(Invoice.class));
        verify(repository, never()).save(any(Invoice.class));
    }

    @Test
    void smtpFailureStillConsumesAttemptsUpToThree() {
        Invoice pending = cancelledPendingMail();
        when(repository.findByStatusAndDueDateBefore(eq(InvoiceStatus.ISSUED), any(LocalDateTime.class))).thenReturn(List.of());
        when(repository.findCancelledPendingEmail()).thenReturn(List.of(pending));
        when(mailService.isEnabled()).thenReturn(true);
        when(mailService.sendCancellationEmail(pending)).thenReturn(false);

        for (int i = 0; i < 4; i++) {
            service.runOverdueCheck();
        }
        assertEquals(3, pending.getCancellationMailAttempts());
        assertNull(pending.getCancellationMailSentAt());
        verify(mailService, times(3)).sendCancellationEmail(pending);
    }

    /** Message exact de reservation-service (ReservationMapper.toEvent). */
    @Test
    void reservationRequestedMessageCreatesTheInvoiceOfTheGuest() {
        Map<String, Object> message = new HashMap<>();
        message.put("eventId", "reservation-12-pending");
        message.put("reservationId", 12);
        message.put("userId", "5");
        message.put("ownerId", "7");
        message.put("roomId", 3);
        message.put("customerName", "Lina");
        message.put("roomLabel", "Chambre 3");
        message.put("nights", 2);
        message.put("totalAmount", 240.0);
        message.put("currency", "TND");
        message.put("expiresAt", "2026-12-26T10:15:30.123456");
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
        when(customerDirectory.findEmail("5")).thenReturn("lina@example.com");

        new ReservationListener(service).on(message, "reservation.requested");

        verify(repository).save(argThat((Invoice i) -> i.getReservationId() == 12L && i.getUserId().equals("5")
                && i.getOwnerId().equals("7") && i.getCustomerEmail().equals("lina@example.com")
                && i.getStatus() == InvoiceStatus.ISSUED));
    }

    /** reservation-service écoute invoice.paid et invoice.failed et exige un reservationId. */
    @Test
    void overdueInvoiceTellsTheReservationServiceOnlyWhenThereIsAReservation() {
        Invoice linked = overdue(60L, 12L);
        when(repository.findByStatusAndDueDateBefore(eq(InvoiceStatus.ISSUED), any(LocalDateTime.class))).thenReturn(List.of(linked, overdue(61L, null)));
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));

        assertEquals(2, service.runOverdueCheck().getCancelledCount());
        verify(events).publishSafely(eq("invoice.failed"), argThat(p -> p.get("reservationId").equals(12L)
                && p.get("ownerId").equals("7") && p.get("eventId").equals("invoice-60-cancelled")));
        verifyNoMoreInteractions(events);
    }

    @Test
    void molliePaymentConfirmsTheReservation() {
        Invoice invoice = overdue(62L, 13L);
        invoice.setGatewayPaymentRef("tr_62");
        when(repository.findByGatewayPaymentRef("tr_62")).thenReturn(Optional.of(invoice));
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentGateway.getPayment("tr_62")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_62", "paid", "EUR", new BigDecimal("30.00"), "INV-62"));

        assertEquals(InvoiceStatus.PAID, service.verifyMolliePayment("tr_62").getStatus());
        service.verifyMolliePayment("tr_62");
        verify(events, times(1)).publishSafely(eq("invoice.paid"), argThat(p -> p.get("reservationId").equals(13L)));
    }

    private Invoice overdue(Long id, Long reservationId) {
        Invoice i = new Invoice();
        i.setId(id);
        i.setInvoiceNumber("INV-" + id);
        i.setReservationId(reservationId);
        i.setUserId("5");
        i.setOwnerId("7");
        i.setCustomerName("Lina");
        i.setStatus(InvoiceStatus.ISSUED);
        i.setCurrency("TND");
        i.setTotalAmount(new BigDecimal("100.00"));
        i.setDueDate(LocalDateTime.now().minusMinutes(1));
        return i;
    }

    private Invoice cancelledPendingMail() {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber("INV-2026-0060");
        invoice.setCustomerEmail("client@example.com");
        invoice.setStatus(InvoiceStatus.CANCELLED);
        invoice.setCancelReason("NON_PAYEE");
        return invoice;
    }

    @Test
    void createFromRealReservationTakesEmailFromUserProfile() {
        ReservationDto dto = new ReservationDto();
        dto.setId(1L); dto.setRoomId(4L); dto.setGuestId("guest-uuid"); dto.setGuestName("Mohamed Khouni");
        dto.setCheckIn(LocalDate.of(2027, 1, 10)); dto.setCheckOut(LocalDate.of(2027, 1, 12));
        dto.setTotalAmount(new BigDecimal("200.00"));
        when(reservationGateway.getReservation(1L)).thenReturn(dto);
        when(customerDirectory.findEmail("guest-uuid")).thenReturn("client@example.com");
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));

        InvoiceResponse response = service.createFromReservation(1L);

        assertEquals("client@example.com", response.getCustomerEmail());
        assertEquals("guest-uuid", response.getUserId());
        assertEquals("Mohamed Khouni", response.getCustomerName());
        assertEquals(0, new BigDecimal("200.00").compareTo(response.getSubtotal().subtract(
                response.getLines().stream().filter(l -> l.getLineType() == LineType.FEE)
                        .map(InvoiceLineResponse::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add))));
    }

    @Test
    void reservationIsInvoicedEvenWithoutUserProfile() {
        ReservationDto dto = new ReservationDto();
        dto.setId(2L); dto.setGuestId("inconnu"); dto.setTotalAmount(new BigDecimal("50.00"));
        when(reservationGateway.getReservation(2L)).thenReturn(dto);
        when(customerDirectory.findEmail("inconnu")).thenReturn(null);
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));

        assertNull(service.createFromReservation(2L).getCustomerEmail());
    }

    @Test
    void confirmedEventWithTotalAmountIsAccepted() {
        when(repository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
        ReservationListener listener = new ReservationListener(service);

        listener.on(Map.of("reservationId", 3, "userId", "guest", "totalAmount", 120), "reservation.confirmed");

        verify(repository).save(argThat((Invoice i) -> i.getReservationId() == 3L));
        assertThrows(AmqpRejectAndDontRequeueException.class,
                () -> listener.on(Map.of("reservationId", 4, "userId", "guest"), "reservation.confirmed"));
    }

    @Test
    void payOnlineReusesOnlyAnOpenPaymentLink() {
        Invoice inv = new Invoice();
        inv.setId(50L);
        inv.setInvoiceNumber("INV-2026-0050");
        inv.setCurrency("TND");
        inv.setTotalAmount(new BigDecimal("100.00"));
        inv.setStatus(InvoiceStatus.ISSUED);
        inv.setDueDate(LocalDateTime.now().plusMinutes(5));
        inv.setGatewayPaymentRef("tr_old");
        inv.setPaymentLink("https://www.mollie.com/checkout/old");
        inv.setPaymentAttemptedAt(LocalDateTime.now());
        when(repository.findById(50L)).thenReturn(Optional.of(inv));

        when(paymentGateway.getPayment("tr_old")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_old", "open", "EUR", new BigDecimal("30.00"), "INV-2026-0050"));
        assertEquals("tr_old", service.payOnline(50L).getPaymentId());

        when(paymentGateway.getPayment("tr_old")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_old", "paid", "EUR", new BigDecimal("30.00"), "INV-2026-0050"));
        assertThrows(ConflictException.class, () -> service.payOnline(50L));

        when(paymentGateway.getPayment("tr_old")).thenReturn(
                new PaymentGateway.PaymentDetails("tr_old", "failed", "EUR", new BigDecimal("30.00"), "INV-2026-0050"));
        when(paymentGateway.createPayment(any(), any(), any(), any()))
                .thenReturn(new PaymentGateway.CreatePaymentResult("tr_new", "https://www.mollie.com/checkout/new"));
        assertEquals("tr_new", service.payOnline(50L).getPaymentId());
    }

    @Test
    void statsWithoutDatesUseExplicitBounds() {
        service.getStats(null, null, null);

        verify(repository).countByStatusFiltered(isNull(), notNull(), notNull());
        verify(repository).sumAmountsFiltered(isNull(), notNull(), notNull());
        verify(repository).sumByMonthFiltered(isNull(), notNull(), notNull());
    }
}
