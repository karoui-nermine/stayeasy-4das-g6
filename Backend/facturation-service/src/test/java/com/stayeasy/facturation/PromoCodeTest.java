package com.stayeasy.facturation;

import com.stayeasy.facturation.client.CustomerDirectory;
import com.stayeasy.facturation.client.ReservationGateway;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.*;
import com.stayeasy.facturation.exception.*;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.payment.PaymentGateway;
import com.stayeasy.facturation.repository.*;
import com.stayeasy.facturation.security.IdentityProvider;
import com.stayeasy.facturation.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Règles des codes promo sur une vraie base H2, avec de vraies transactions. */
@DataJpaTest(properties = {"spring.datasource.url=jdbc:h2:mem:promo;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop"})
@ContextConfiguration(classes = PromoCodeTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PromoCodeTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired InvoiceService service;
    @Autowired PromoCodeService promos;
    @Autowired InvoiceRepository invoices;
    @Autowired PromoCodeRepository codes;
    @Autowired IdentityProvider identity;
    @Autowired PaymentGateway gateway;

    @BeforeEach
    void setUp() {
        reset(identity, gateway);
    }

    @AfterEach
    void clean() {
        invoices.deleteAll();
        codes.deleteAll();
    }

    @Test
    void aPercentCodeLowersTheTotalBeforeTaxAndCanBeRemoved() {
        percent("noel10", null);
        Long id = invoice(uuid(1), null, 100);
        InvoiceResponse r = service.applyPromoCode(id, " Noel10 ");
        assertEquals("NOEL10", r.getPromoCode());
        assertAmounts("10.00", "17.10", "107.10", r);
        assertEquals(1, promos.findAll().get(0).uses());
        assertAmounts("0.00", "19.00", "119.00", service.removePromoCode(id));
        assertEquals(0, promos.findAll().get(0).uses());
        assertEquals("NOEL10", service.applyPromoCode(id, "NOEL10").getPromoCode()); // réutilisable après retrait
    }

    @Test
    void aFixedCodeMustLeaveSomethingToPay() {
        create("MOINS50", null, "50", null, TODAY, null);
        assertAmounts("50.00", "9.50", "59.50", service.applyPromoCode(invoice(uuid(1), null, 100), "MOINS50"));
        Long small = invoice(uuid(2), null, 50);
        assertRefused("inférieur à 1", () -> service.applyPromoCode(small, "MOINS50"));
        assertNull(invoices.findById(small).orElseThrow().getPromoCode());
    }

    @Test
    void unusableCodesAreRefusedWithAClearReason() {
        Long id = invoice(uuid(1), null, 100);
        create("DEMAIN", "10", null, TODAY.plusDays(1), TODAY.plusDays(5), null);
        percent("COUPE", null);
        promos.setActive("coupe", false);
        PromoCode old = codes.findByCode("DEMAIN").orElseThrow();
        assertRefused("n'existe pas", () -> service.applyPromoCode(id, "RIEN"));
        assertRefused("pas encore", () -> service.applyPromoCode(id, "DEMAIN"));
        assertRefused("désactivé", () -> service.applyPromoCode(id, "COUPE"));
        old.setStartDate(null);
        old.setEndDate(TODAY.minusDays(1));
        codes.save(old);
        assertRefused("expiré", () -> service.applyPromoCode(id, "DEMAIN"));
        asGuest(uuid(1)); // le visiteur n'apprend pas si le code existe
        assertRefused("n'est pas valable", () -> service.applyPromoCode(id, "RIEN"));
        assertRefused("n'est pas valable", () -> service.applyPromoCode(id, "COUPE"));
    }

    @Test
    void aVisitorUsesACodeOnlyOnceButGetsItBackWhenTheInvoiceIsCancelled() {
        percent("NOEL10", null);
        Long first = invoice(uuid(1), "a@test.tn", 100), second = invoice(uuid(1), null, 100), byMail = invoice("proprio", "A@test.tn", 100);
        service.applyPromoCode(first, "NOEL10");
        assertRefused("déjà utilisé", () -> service.applyPromoCode(second, "NOEL10"));
        assertRefused("déjà utilisé", () -> service.applyPromoCode(byMail, "NOEL10"));
        service.applyPromoCode(invoice(uuid(2), null, 100), "NOEL10");
        service.cancel(first, "essai");
        service.applyPromoCode(second, "NOEL10");
        assertEquals(2, promos.findAll().get(0).uses());
    }

    @Test
    void invoicesWithoutIdentifiedVisitorAreNotMatchedByName() {
        percent("NOEL10", null);
        service.applyPromoCode(invoice("proprio", null, 100), "NOEL10");
        assertDoesNotThrow(() -> service.applyPromoCode(invoice("proprio", null, 100), "NOEL10"));
    }

    @Test
    void theMaximumHoldsWithSimultaneousRequests() throws Exception {
        percent("TROIS", 3);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) ids.add(invoice(uuid(i), null, 100));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (Long id : ids) results.add(pool.submit(() -> {
            start.await();
            try { service.applyPromoCode(id, "TROIS"); return true; } catch (ConflictException e) { return false; }
        }));
        start.countDown();
        int accepted = 0;
        for (Future<Boolean> f : results) if (f.get(20, TimeUnit.SECONDS)) accepted++;
        pool.shutdown();
        assertEquals(3, accepted);
        assertEquals(PromoCodeResponse.State.EXHAUSTED, promos.findAll().get(0).state());
    }

    @Test
    void onlyOneDiscountPerPayableInvoice() {
        percent("NOEL10", null);
        percent("AUTRE", null);
        Long id = invoice(uuid(1), null, 100);
        service.applyPromoCode(id, "NOEL10");
        assertRefused("déjà le code", () -> service.applyPromoCode(id, "AUTRE"));
        InvoiceUpdateRequest manual = new InvoiceUpdateRequest();
        manual.setDiscountPercent(BigDecimal.TEN);
        assertRefused("Retire d'abord", () -> service.update(id, manual));
        Long discounted = invoice(uuid(2), null, 100);
        service.update(discounted, manual);
        assertRefused("déjà une remise", () -> service.applyPromoCode(discounted, "NOEL10"));
        Long paid = invoice(uuid(3), null, 100);
        service.pay(paid, null);
        assertRefused("plus à payer", () -> service.applyPromoCode(paid, "NOEL10"));
        service.pay(id, null);
        assertRefused("plus à payer", () -> service.removePromoCode(id));
        Invoice late = invoices.findById(invoice(uuid(4), null, 100)).orElseThrow();
        late.setDueDate(LocalDateTime.now().minusMinutes(1));
        invoices.save(late);
        assertRefused("plus à payer", () -> service.applyPromoCode(late.getId(), "NOEL10"));
    }

    @Test
    void theDiscountFollowsTheLinesAndIsNotCopied() {
        percent("NOEL10", null);
        Long id = invoice(uuid(1), null, 100);
        service.applyPromoCode(id, "NOEL10");
        service.addLine(id, line("Extra", 50));
        assertAmounts("15.00", "25.65", "160.65", service.findById(id));
        InvoiceResponse copy = service.duplicate(id);
        assertNull(copy.getPromoCode());
        assertAmounts("0.00", "28.50", "178.50", copy);
    }

    @Test
    void aPercentDiscountFollowsTheLinesUntilAFixedAmountReplacesIt() {
        Long id = invoice(uuid(1), null, 100);
        InvoiceUpdateRequest tenPercent = new InvoiceUpdateRequest();
        tenPercent.setDiscountPercent(BigDecimal.TEN);
        assertAmounts("10.00", "17.10", "107.10", service.update(id, tenPercent));
        service.addLine(id, line("Extra", 50));
        assertAmounts("15.00", "25.65", "160.65", service.findById(id));
        InvoiceUpdateRequest fixed = new InvoiceUpdateRequest();
        fixed.setDiscountAmount(new BigDecimal("20"));
        service.update(id, fixed);
        service.addLine(id, line("Autre", 50));
        assertAmounts("20.00", "34.20", "214.20", service.findById(id));
    }

    @Test
    void newReservationDatesChangeTheUnpaidInvoiceWithItsPromoCodeAndManualLines() {
        percent("NOEL10", null);
        service.onReservationRequested(7L, stay(2, "200"));
        Long id = invoices.findByReservationId(7L).orElseThrow().getId();
        service.addLine(id, line("Petit déjeuner", 50));
        service.applyPromoCode(id, "NOEL10");
        assertAmounts("25.00", "42.75", "267.75", service.findById(id));
        service.onReservationUpdated(7L, stay(5, "500"));
        assertAmounts("55.00", "94.05", "589.05", service.findById(id));
        InvoiceLineResponse night = service.getLines(id).get(0);
        assertEquals(5, night.getQuantity());
        assertEquals(new BigDecimal("100.00"), night.getUnitPrice());
        service.onReservationUpdated(7L, stay(3, "100")); // montant non divisible : 3 x 33,33 + 0,01
        assertAmounts("15.00", "25.65", "160.65", service.findById(id));
        service.onReservationUpdated(7L, stay(2, "200"));
        assertAmounts("25.00", "42.75", "267.75", service.findById(id));
    }

    @Test
    void newReservationDatesNeverChangeAPaidInvoiceNorAnOpenPayment() {
        service.onReservationUpdated(99L, stay(1, "100")); // aucune facture : sans effet
        service.onReservationRequested(8L, stay(2, "200"));
        Invoice i = invoices.findByReservationId(8L).orElseThrow();
        i.setGatewayPaymentRef("tr_1");
        invoices.save(i);
        when(gateway.getPayment("tr_1")).thenReturn(payment("open"));
        assertRefused("déjà ouvert", () -> service.onReservationUpdated(8L, stay(5, "500")));
        service.pay(i.getId(), null);
        service.onReservationUpdated(8L, stay(5, "500"));
        assertAmounts("0.00", "38.00", "238.00", service.findById(i.getId()));
    }

    private static Map<String, Object> stay(int nights, String total) {
        return Map.of("userId", uuid(1), "ownerId", "o", "roomLabel", "Chambre 7", "nights", nights,
                "totalAmount", new BigDecimal(total), "currency", "TND");
    }

    @Test
    void anOpenPaymentAtTheOldPriceIsClosedOrBlocksTheCode() {
        percent("NOEL10", null);
        Long id = invoice(uuid(1), null, 100);
        Invoice i = invoices.findById(id).orElseThrow();
        i.setGatewayPaymentRef("tr_1");
        i.setPaymentLink("https://mollie/1");
        invoices.save(i);
        when(gateway.getPayment("tr_1")).thenReturn(payment("open"));
        assertRefused("déjà ouvert", () -> service.applyPromoCode(id, "NOEL10"));
        assertEquals("tr_1", service.findById(id).getGatewayPaymentRef());
        when(gateway.getPayment("tr_1")).thenReturn(payment("paid"));
        assertRefused("déjà été effectué", () -> service.applyPromoCode(id, "NOEL10"));
        when(gateway.getPayment("tr_1")).thenReturn(payment("open"));
        when(gateway.cancelPayment("tr_1")).thenReturn(true);
        assertNull(service.applyPromoCode(id, "NOEL10").getGatewayPaymentRef());
        when(gateway.createPayment(any(), any(), any(), any())).thenReturn(new PaymentGateway.CreatePaymentResult("tr_2", "https://mollie/2"));
        assertEquals(new BigDecimal("32.13"), service.payOnline(id).getAmount()); // 107,10 TND × 0,30
    }

    @Test
    void guestsActOnTheirInvoicesOnlyAndNeverManageCodes() {
        percent("NOEL10", null);
        Long mine = invoice(uuid(1), null, 100), other = invoice(uuid(2), null, 100);
        asGuest(uuid(1));
        assertEquals("NOEL10", service.applyPromoCode(mine, "NOEL10").getPromoCode());
        assertThrows(ForbiddenException.class, () -> service.applyPromoCode(other, "NOEL10"));
        assertThrows(ForbiddenException.class, () -> service.removePromoCode(other));
        assertThrows(ForbiddenException.class, () -> promos.findAll());
        assertThrows(ForbiddenException.class, () -> percent("PIRATE", null));
        assertThrows(ForbiddenException.class, () -> promos.setActive("NOEL10", false));
    }

    @Test
    void creationChecksTheData() {
        percent("NOEL10", null);
        assertRefused("existe déjà", () -> percent("noel10", null));
        assertThrows(BadRequestException.class, () -> create("X10", "10", "5", null, TODAY, null));
        assertThrows(BadRequestException.class, () -> create("X10", null, null, null, TODAY, null));
        assertThrows(BadRequestException.class, () -> create("X10", "10", null, null, TODAY.minusDays(1), null));
        assertThrows(BadRequestException.class, () -> create("X10", "10", null, TODAY.plusDays(3), TODAY.plusDays(1), null));
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var v = factory.getValidator();
            BigDecimal ten = BigDecimal.TEN;
            assertTrue(v.validate(new PromoCodeRequest("NOEL10", ten, null, null, TODAY, 5)).isEmpty());
            assertEquals(1, v.validate(new PromoCodeRequest("A-B", ten, null, null, TODAY, 5)).size());
            assertEquals(1, v.validate(new PromoCodeRequest("ABC", new BigDecimal("100"), null, null, TODAY, 5)).stream().map(c -> c.getPropertyPath().toString()).distinct().count());
            assertEquals(1, v.validate(new PromoCodeRequest("ABC", ten, null, null, null, 5)).size());
            assertEquals(1, v.validate(new PromoCodeRequest("ABC", ten, null, null, TODAY, 0)).size());
        }
    }

    private void asGuest(String id) {
        when(identity.isSecurityEnabled()).thenReturn(true);
        when(identity.getCurrentUserId()).thenReturn(id);
        when(identity.getCurrentUserRole()).thenReturn("VOYAGEUR_ETUDIANT");
    }

    private void percent(String code, Integer max) { create(code, "10", null, null, TODAY, max); }

    private void create(String code, String percent, String amount, LocalDate start, LocalDate end, Integer max) {
        promos.create(new PromoCodeRequest(code, percent == null ? null : new BigDecimal(percent), amount == null ? null : new BigDecimal(amount), start, end, max));
    }

    private Long invoice(String user, String email, int price) {
        InvoiceCreateRequest req = new InvoiceCreateRequest();
        req.setUserId(user);
        req.setCustomerName("Client");
        req.setCustomerEmail(email);
        req.setLines(List.of(line("Nuit", price)));
        Long id = service.create(req).getId();
        return id;
    }

    private static InvoiceLineRequest line(String description, int price) {
        InvoiceLineRequest l = new InvoiceLineRequest();
        l.setDescription(description);
        l.setQuantity(1);
        l.setUnitPrice(BigDecimal.valueOf(price));
        return l;
    }

    private static PaymentGateway.PaymentDetails payment(String status) {
        return new PaymentGateway.PaymentDetails("tr_1", status, "EUR", new BigDecimal("35.70"), "x");
    }

    private static String uuid(int n) { return new UUID(0, n).toString(); }

    private static void assertRefused(String text, org.junit.jupiter.api.function.Executable call) {
        String message = assertThrows(ConflictException.class, call).getMessage();
        assertTrue(message.contains(text), message);
    }

    private void assertAmounts(String discount, String tax, String total, InvoiceResponse r) {
        // relu en base : une seule ligne de taxe, au bon montant
        assertEquals(List.of(new BigDecimal(tax)), service.getLines(r.getId()).stream().filter(l -> l.getLineType() == LineType.TAX).map(InvoiceLineResponse::getLineTotal).toList());
        assertEquals(List.of(new BigDecimal(discount), new BigDecimal(tax), new BigDecimal(total)),
                List.of(r.getDiscountAmount(), r.getTaxAmount(), r.getTotalAmount()));
    }

    @Configuration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = Invoice.class)
    @EnableJpaRepositories(basePackageClasses = InvoiceRepository.class)
    @Import(PromoCodeService.class)
    static class Config {
        @Bean IdentityProvider identity() { return mock(IdentityProvider.class); }
        @Bean PaymentGateway gateway() { return mock(PaymentGateway.class); }
        @Bean InvoiceService service(InvoiceRepository repository, InvoiceLineRepository lines, IdentityProvider identity, PaymentGateway gateway, PromoCodeService promos) {
            AtomicInteger n = new AtomicInteger();
            InvoiceNumberGenerator numbers = mock(InvoiceNumberGenerator.class);
            when(numbers.nextNumber()).thenAnswer(x -> "INV-" + n.incrementAndGet());
            return new InvoiceService(repository, lines, new InvoiceMapper(), mock(EventPublisher.class), mock(ReservationGateway.class), numbers,
                    identity, gateway, mock(InvoiceMailService.class), mock(CustomerDirectory.class), promos, new BigDecimal("0.19"), BigDecimal.ZERO,
                    BigDecimal.ZERO, Duration.ofMinutes(5), 7, 20, "TND", "EUR", new BigDecimal("0.30"));
        }
    }
}
