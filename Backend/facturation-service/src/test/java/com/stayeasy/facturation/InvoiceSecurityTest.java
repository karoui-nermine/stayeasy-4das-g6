package com.stayeasy.facturation;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.stayeasy.facturation.config.SecurityConfig;
import com.stayeasy.facturation.controller.InvoiceController;
import com.stayeasy.facturation.controller.PromoCodeController;
import com.stayeasy.facturation.dto.InvoiceFacts;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.exception.GlobalExceptionHandler;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.repository.InvoiceLineRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.repository.PromoCodeRepository;
import com.stayeasy.facturation.client.CustomerDirectory;
import com.stayeasy.facturation.client.ReservationGateway;
import com.stayeasy.facturation.payment.PaymentGateway;
import com.stayeasy.facturation.security.IdentityProvider;
import com.stayeasy.facturation.security.JwtIdentityProvider;
import com.stayeasy.facturation.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import jakarta.servlet.Filter;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Accès aux factures avec de vrais jetons signés : voyageurs A et B, propriétaire, technicien, jeton absent ou faux. */
@SpringJUnitWebConfig(InvoiceSecurityTest.Config.class)
class InvoiceSecurityTest {

    private static final String ISSUER = "http://keycloak.test/realms/stayeasy";
    private static final RSAKey KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("cle").generate();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Petit serveur qui publie la clé publique, comme l'adresse « certs » de Keycloak. */
    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) throws java.io.IOException {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        byte[] keys = new JWKSet(KEY.toPublicJWK()).toString().getBytes();
        server.createContext("/certs", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, keys.length);
            try (var out = exchange.getResponseBody()) { out.write(keys); }
        });
        server.setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
        String jwt = "spring.security.oauth2.resourceserver.jwt.";
        registry.add(jwt + "issuer-uri", () -> ISSUER);
        registry.add(jwt + "jwk-set-uri", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/certs");
        registry.add(jwt + "audiences", () -> "stayeasy-api");
    }

    @Autowired WebApplicationContext context;
    @Autowired InvoiceRepository repository;
    @Autowired PaymentGateway gateway;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(repository, gateway);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        for (Invoice invoice : List.of(invoice(1L, "A", "a@test.tn"), invoice(2L, "B", "b@test.tn"), invoice(3L, "proprio", "A@test.tn"))) {
            when(repository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
            when(repository.findByReservationId(invoice.getId())).thenReturn(Optional.of(invoice));
            when(repository.findByGatewayPaymentRef("tr_" + invoice.getId())).thenReturn(Optional.of(invoice));
        }
        when(repository.findAllFacts()).thenReturn(List.of(facts(1, "A", "a@test.tn"), facts(2, "B", "b@test.tn"), facts(3, "proprio", "A@test.tn")));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(gateway.createPayment(any(), any(), any(), any())).thenReturn(new PaymentGateway.CreatePaymentResult("tr_new", "https://www.mollie.com/checkout/x"));
    }

    @Test
    void withoutAValidTokenEverythingIsRefused() throws Exception {
        for (String path : List.of("", "/1", "/1/pdf", "/stats", "/stats/dashboard", "/mollie/verify/tr_1", "/admin/dead-letters")) {
            check(HttpMethod.GET, path, null, 401);
            check(HttpMethod.GET, path, token(OTHER_KEY, ISSUER, "A", "PROPRIETAIRE", true, 300), 401);
        }
        check(HttpMethod.GET, "/1", token(KEY, ISSUER, "autre-api", "A", "VOYAGEUR_ETUDIANT", true, 300), 401);
        check(HttpMethod.GET, "/1", token(KEY, "http://autre", "A", "VOYAGEUR_ETUDIANT", true, 300), 401);
        check(HttpMethod.GET, "/1", token(KEY, ISSUER, "A", "VOYAGEUR_ETUDIANT", true, -300), 401);
        mvc.perform(request(HttpMethod.GET, "/api/invoices/1").header("X-User-Id", "A").header("X-User-Role", "PROPRIETAIRE"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aGuestReadsAndPaysOnlyTheirOwnInvoices() throws Exception {
        String a = guest("A");
        for (String path : List.of("/1", "/1/pdf", "/1/lines", "/reservation/1", "/3")) check(HttpMethod.GET, path, a, 200);
        for (String path : List.of("/2", "/2/pdf", "/2/lines", "/reservation/2", "/mollie/verify/tr_2")) check(HttpMethod.GET, path, a, 403);
        check(HttpMethod.POST, "/1/pay-online", a, 200);
        check(HttpMethod.POST, "/2/pay-online", a, 403);
        check(HttpMethod.GET, "/1", guest("B"), 403);
        check(HttpMethod.GET, "/2", guest("B"), 200);
    }

    @Test
    void anUnverifiedEmailGivesNoAccess() throws Exception {
        check(HttpMethod.GET, "/3", token(KEY, ISSUER, "A", "VOYAGEUR_ETUDIANT", false, 300), 403);
    }

    @Test
    void theDashboardIgnoresTheVisitorAskedByAGuest() throws Exception {
        mvc.perform(request(HttpMethod.GET, "/api/invoices/stats/dashboard").param("visitor", "id:B").header("Authorization", "Bearer " + guest("A")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiceCount").value(2))
                .andExpect(jsonPath("$.invoices.length()").value(2));
        mvc.perform(request(HttpMethod.GET, "/api/invoices/stats/dashboard").header("Authorization", "Bearer " + owner()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiceCount").value(3));
    }

    /** Le tableau de bord du site compte les éléments du tableau reçu sans « page » ; l'écran des factures demande des pages. */
    @Test
    @SuppressWarnings("unchecked")
    void theListIsAnArrayWithoutPageAndAPageWithIt() throws Exception {
        List<Invoice> two = List.of(invoice(1L, "A", "a@test.tn"), invoice(4L, "A", "a@test.tn"));
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(i -> new PageImpl<>(two, i.getArgument(1), 2));
        mvc.perform(request(HttpMethod.GET, "/api/invoices").header("Authorization", "Bearer " + guest("A")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[1].id").value(4));
        mvc.perform(request(HttpMethod.GET, "/api/invoices").param("page", "0").header("Authorization", "Bearer " + guest("A")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void aGuestCannotManageInvoices() throws Exception {
        String a = guest("A");
        for (String path : List.of("", "/1/lines", "/from-reservation/1", "/1/duplicate", "/1/mark-sent", "/1/pay", "/1/verify", "/1/cancel",
                "/test/simulate-reservation-confirmed", "/admin/run-overdue-check", "/admin/send-test-mail", "/admin/dead-letters/requeue")) {
            check(HttpMethod.POST, path, a, 403);
        }
        for (String path : List.of("/1/status", "/1/cancel")) check(HttpMethod.PATCH, path, a, 403);
        check(HttpMethod.PUT, "/1", a, 403);
        check(HttpMethod.DELETE, "/1", a, 403);
        check(HttpMethod.GET, "/stats", a, 403);
        check(HttpMethod.GET, "/admin/dead-letters", a, 403);
        check(HttpMethod.GET, "/promo-codes", a, 403);
        check(HttpMethod.POST, "/promo-codes", a, 403);
        check(HttpMethod.PATCH, "/promo-codes/NOEL10", a, 403);
        check(HttpMethod.DELETE, "/2/promo-code", a, 403);
        checkBody(HttpMethod.POST, "/2/promo-code", a, "{\"code\":\"NOEL10\"}", 403);
        checkBody(HttpMethod.POST, "/1/promo-code", a, "{\"code\":\"INCONNU\"}", 409);
        check(HttpMethod.GET, "/promo-codes", null, 401);
        check(HttpMethod.GET, "/promo-codes", owner(), 200);
        verify(repository, never()).save(any());
    }

    @Test
    void theOwnerKeepsFullAccessAndOtherRolesHaveNone() throws Exception {
        for (String path : List.of("/1", "/2", "/2/pdf", "/reservation/2")) check(HttpMethod.GET, path, owner(), 200);
        check(HttpMethod.POST, "/2/pay", owner(), 200);
        check(HttpMethod.GET, "/1", token(KEY, ISSUER, "T", "EQUIPE_TECHNIQUE", true, 300), 403);
        check(HttpMethod.POST, "/mollie/webhook", null, 200);
    }

    private void check(HttpMethod method, String path, String token, int expected) throws Exception {
        var call = request(method, "/api/invoices" + path).contentType("application/json");
        if (token != null) call.header("Authorization", "Bearer " + token);
        mvc.perform(call).andExpect(result -> org.junit.jupiter.api.Assertions.assertEquals(expected, result.getResponse().getStatus(), method + " " + path));
    }

    private void checkBody(HttpMethod method, String path, String token, String body, int expected) throws Exception {
        mvc.perform(request(method, "/api/invoices" + path).contentType("application/json").content(body).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected));
    }

    private static String guest(String id) { return token(KEY, ISSUER, id, "VOYAGEUR_ETUDIANT", true, 300); }
    private static String owner() { return token(KEY, ISSUER, "O", "PROPRIETAIRE", true, 300); }

    private static String token(RSAKey key, String issuer, String id, String role, boolean verified, int seconds) {
        return token(key, issuer, "stayeasy-api", id, role, verified, seconds);
    }

    /** Même forme de jeton que Keycloak (RS256, rôles du client apiGateway). */
    private static String token(RSAKey key, String issuer, String audience, String id, String role, boolean verified, int seconds) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(id).issuedAt(now.minusSeconds(600)).expiresAt(now.plusSeconds(seconds))
                .claim("resource_access", Map.of("apiGateway", Map.of("roles", List.of(role)))).claim("email", id.toLowerCase() + "@test.tn").claim("email_verified", verified).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key))).encode(
                JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).getTokenValue();
    }

    private static Invoice invoice(Long id, String user, String email) {
        Invoice i = new Invoice();
        i.setId(id); i.setInvoiceNumber("INV-" + id); i.setReservationId(id); i.setUserId(user); i.setCustomerName(user); i.setCustomerEmail(email);
        i.setStatus(InvoiceStatus.ISSUED); i.setCurrency("TND"); i.setTotalAmount(BigDecimal.TEN); i.setSubtotal(BigDecimal.TEN);
        i.setTaxAmount(BigDecimal.ZERO); i.setDiscountAmount(BigDecimal.ZERO);
        i.setCreatedAt(LocalDateTime.now()); i.setDueDate(LocalDateTime.now().plusDays(1));
        return i;
    }

    private static InvoiceFacts facts(long id, String user, String email) {
        return new InvoiceFacts(id, "INV-" + id, id, user, "O", user, email, InvoiceStatus.ISSUED, BigDecimal.TEN, LocalDateTime.now());
    }

    @Configuration
    @EnableWebMvc
    @ImportAutoConfiguration(OAuth2ResourceServerAutoConfiguration.class)
    @Import({SecurityConfig.class, JwtIdentityProvider.class, InvoiceController.class, PromoCodeController.class, PromoCodeService.class, GlobalExceptionHandler.class, InvoiceDashboardService.class, InvoicePdfService.class})
    static class Config {
        @Bean InvoiceRepository repository() { return mock(InvoiceRepository.class); }
        @Bean PaymentGateway gateway() { return mock(PaymentGateway.class); }
        @Bean PromoCodeRepository promoCodes() { return mock(PromoCodeRepository.class); }
        @Bean DeadLetterService deadLetters() { return mock(DeadLetterService.class); }
        @Bean InvoiceService service(InvoiceRepository repository, IdentityProvider identity, PaymentGateway gateway, PromoCodeService promo) {
            return new InvoiceService(repository, mock(InvoiceLineRepository.class), new InvoiceMapper(), mock(EventPublisher.class),
                    mock(ReservationGateway.class), mock(InvoiceNumberGenerator.class), identity, gateway, mock(InvoiceMailService.class),
                    mock(CustomerDirectory.class), promo, new BigDecimal("0.19"), BigDecimal.ZERO, BigDecimal.ZERO, Duration.ofMinutes(5), 7, 20, "TND", "EUR", new BigDecimal("0.30"));
        }
    }
}
