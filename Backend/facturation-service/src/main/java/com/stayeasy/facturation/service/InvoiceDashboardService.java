package com.stayeasy.facturation.service;

import com.stayeasy.facturation.dto.InvoiceDashboardResponse;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.InvoiceItem;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.Period;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.StatusShare;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.Totals;
import com.stayeasy.facturation.dto.InvoiceDashboardResponse.Visitor;
import com.stayeasy.facturation.dto.InvoiceFacts;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.exception.ForbiddenException;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.security.IdentityProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Statistiques de facturation par statut, par période et par visiteur. */
@Service
public class InvoiceDashboardService {

    static final String NO_VISITOR = "none";
    private static final String ID_PREFIX = "id:";
    private static final int MIN_MONTHS = 6;
    private static final int MAX_DAYS = 31;

    private final InvoiceRepository repository;
    private final IdentityProvider identityProvider;

    public InvoiceDashboardService(InvoiceRepository repository, IdentityProvider identityProvider) {
        this.repository = repository;
        this.identityProvider = identityProvider;
    }

    public InvoiceDashboardResponse getDashboard(String visitor, LocalDateTime from, LocalDateTime to) {
        List<InvoiceFacts> all = repository.findAllFacts();
        String effectiveVisitor = visitor == null || visitor.isBlank() ? null : visitor;
        if (identityProvider.isSecurityEnabled()) {
            String actorId = identityProvider.getCurrentUserId();
            String role = identityProvider.getCurrentUserRole();
            if (actorId == null || actorId.isBlank()) {
                throw new ForbiddenException("Utilisateur non identifié");
            }
            if ("PROPRIETAIRE".equals(role)) {
                all = all.stream().filter(i -> actorId.equals(i.ownerId())).toList();
            } else if (!"ADMIN".equals(role)) {
                // Un voyageur ne voit que ses factures : même identifiant, ou même e-mail vérifié.
                String email = text(identityProvider.getVerifiedEmail());
                return build(all.stream()
                        .filter(i -> actorId.equals(i.userId()) || (email != null && email.equals(text(i.customerEmail())))).toList(),
                        null, true, from, to, LocalDate.now());
            }
        }
        return build(all, effectiveVisitor, from, to, LocalDate.now());
    }

    static InvoiceDashboardResponse build(List<InvoiceFacts> all, String visitor, LocalDateTime from,
                                          LocalDateTime to, LocalDate today) {
        return build(all, visitor, visitor != null, from, to, today);
    }

    private static InvoiceDashboardResponse build(List<InvoiceFacts> all, String visitor, boolean withInvoices,
                                                  LocalDateTime from, LocalDateTime to, LocalDate today) {
        // Les visiteurs sont reconnus sur toutes les factures : la période choisie ne change pas leur identité.
        Map<Long, String> keys = visitorKeys(all);
        List<InvoiceFacts> selected = all.stream()
                .filter(i -> visitor == null || visitor.equals(keys.get(i.id())))
                .filter(i -> from == null || !i.createdAt().isBefore(from))
                .filter(i -> to == null || !i.createdAt().isAfter(to))
                .toList();

        boolean daily = from != null && ChronoUnit.DAYS.between(from.toLocalDate(), lastDay(to, today)) < MAX_DAYS;
        List<InvoiceItem> items = !withInvoices ? List.of() : selected.stream()
                .sorted(Comparator.comparing(InvoiceFacts::createdAt).reversed())
                .map(i -> new InvoiceItem(i.id(), i.invoiceNumber(), i.reservationId(), amount(i), i.status(), i.createdAt()))
                .toList();
        return new InvoiceDashboardResponse(totals(selected), shares(selected), daily ? "DAY" : "MONTH",
                daily ? days(selected, from.toLocalDate(), lastDay(to, today)) : months(selected, from, to, today),
                visitors(all, selected, keys), items);
    }

    // --- Visiteurs ---

    /**
     * Identifiant du visiteur, sinon e-mail, sinon nom. Une facture saisie à la main porte l'identifiant de la
     * personne qui l'a créée : cet identifiant n'est retenu que s'il est aussi celui d'un visiteur connu.
     */
    private static Map<Long, String> visitorKeys(List<InvoiceFacts> all) {
        Map<String, String> idByEmail = new HashMap<>();
        Set<String> knownIds = new HashSet<>();
        for (InvoiceFacts i : all) {
            if (hasVisitorId(i)) {
                knownIds.add(i.userId());
                if (text(i.customerEmail()) != null) idByEmail.putIfAbsent(text(i.customerEmail()), i.userId());
            }
        }
        Map<Long, String> keys = new HashMap<>();
        for (InvoiceFacts i : all) {
            String email = text(i.customerEmail());
            String name = text(i.customerName());
            String key;
            if (i.userId() != null && knownIds.contains(i.userId())) key = ID_PREFIX + i.userId();
            else if (email != null) key = idByEmail.containsKey(email) ? ID_PREFIX + idByEmail.get(email) : opaque("email:" + email);
            else key = name != null ? opaque("nom:" + name) : NO_VISITOR;
            keys.put(i.id(), key);
        }
        return keys;
    }

    /** Factures du même visiteur, reconnu par identifiant ou e-mail. Vide s'il n'a qu'un nom. */
    static Set<Long> invoicesOfSameVisitor(List<InvoiceFacts> all, Long invoiceId) {
        Map<Long, String> keys = visitorKeys(all);
        String key = keys.get(invoiceId);
        InvoiceFacts invoice = all.stream().filter(i -> i.id().equals(invoiceId)).findFirst().orElse(null);
        if (invoice == null || (text(invoice.customerEmail()) == null && !key.startsWith(ID_PREFIX))) return Set.of();
        return keys.entrySet().stream().filter(e -> e.getValue().equals(key)).map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    /** Vrai pour une facture issue d'une réservation (visiteur et propriétaire connus) ou un identifiant Keycloak. */
    private static boolean hasVisitorId(InvoiceFacts i) {
        if (i.userId() == null || i.userId().isBlank()) return false;
        return (i.reservationId() != null && i.ownerId() != null) || i.userId().matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    }

    /** Clé sans donnée personnelle : elle circule dans l'adresse de la requête. */
    private static String opaque(String value) {
        return "v:" + UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private static List<Visitor> visitors(List<InvoiceFacts> all, List<InvoiceFacts> selected, Map<Long, String> keys) {
        Map<String, List<InvoiceFacts>> everything = all.stream().collect(Collectors.groupingBy(i -> keys.get(i.id())));
        return selected.stream().collect(Collectors.groupingBy(i -> keys.get(i.id()))).entrySet().stream()
                .map(e -> {
                    Totals t = totals(e.getValue());
                    return new Visitor(e.getKey(), displayName(e.getKey(), everything.get(e.getKey())), t.reservationCount(),
                            t.invoiceCount(), t.billed(), t.paid(), t.unpaid(), t.cancelled());
                })
                .sorted(Comparator.comparing(Visitor::billed).reversed().thenComparing(Visitor::name))
                .toList();
    }

    /** Nom de la facture de réservation la plus récente, sinon de la facture la plus récente. */
    private static String displayName(String key, List<InvoiceFacts> invoices) {
        if (NO_VISITOR.equals(key)) return "Sans visiteur";
        return invoices.stream().filter(i -> text(i.customerName()) != null)
                .max(Comparator.comparing(InvoiceDashboardService::hasVisitorId).thenComparing(InvoiceFacts::createdAt))
                .map(i -> i.customerName().trim()).orElse("Visiteur sans nom");
    }

    // --- Montants et parts ---

    private static BigDecimal amount(InvoiceFacts i) {
        return i.totalAmount() == null ? BigDecimal.ZERO : i.totalAmount();
    }

    private static BigDecimal sum(List<InvoiceFacts> invoices, Predicate<InvoiceStatus> statuses) {
        return invoices.stream().filter(i -> statuses.test(i.status())).map(InvoiceDashboardService::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal billed(List<InvoiceFacts> invoices) {
        return sum(invoices, s -> s != InvoiceStatus.CANCELLED);
    }

    private static BigDecimal paid(List<InvoiceFacts> invoices) {
        return sum(invoices, s -> s == InvoiceStatus.PAID);
    }

    private static Totals totals(List<InvoiceFacts> invoices) {
        BigDecimal billed = billed(invoices);
        BigDecimal paid = paid(invoices);
        Integer rate = billed.signum() == 0 ? null
                : paid.multiply(BigDecimal.valueOf(100)).divide(billed, 0, RoundingMode.HALF_UP).intValue();
        return new Totals(invoices.size(),
                invoices.stream().map(InvoiceFacts::reservationId).filter(Objects::nonNull).distinct().count(),
                billed, paid, sum(invoices, s -> s == InvoiceStatus.ISSUED), sum(invoices, s -> s == InvoiceStatus.CANCELLED), rate);
    }

    private static List<StatusShare> shares(List<InvoiceFacts> invoices) {
        InvoiceStatus[] statuses = InvoiceStatus.values();
        long[] counts = new long[statuses.length];
        invoices.forEach(i -> counts[i.status().ordinal()]++);
        int[] percents = percentages(counts);
        List<StatusShare> shares = new ArrayList<>();
        for (InvoiceStatus status : statuses) {
            shares.add(new StatusShare(status, counts[status.ordinal()], sum(invoices, s -> s == status), percents[status.ordinal()]));
        }
        return shares;
    }

    /** Pourcentages entiers dont la somme fait 100 : le reste va aux plus grandes décimales. */
    static int[] percentages(long[] counts) {
        long total = Arrays.stream(counts).sum();
        int[] result = new int[counts.length];
        if (total == 0) return result;
        List<Integer> order = new ArrayList<>();
        int missing = 100;
        for (int n = 0; n < counts.length; n++) {
            result[n] = (int) (counts[n] * 100 / total);
            missing -= result[n];
            order.add(n);
        }
        order.sort(Comparator.comparing((Integer n) -> counts[n] * 100 % total).reversed());
        for (int n = 0; n < missing; n++) result[order.get(n)]++;
        return result;
    }

    // --- Évolution ---

    private static LocalDate lastDay(LocalDateTime to, LocalDate today) {
        return to == null ? today : to.toLocalDate();
    }

    private static List<Period> days(List<InvoiceFacts> invoices, LocalDate first, LocalDate last) {
        Map<LocalDate, List<InvoiceFacts>> groups = invoices.stream().collect(Collectors.groupingBy(i -> i.createdAt().toLocalDate()));
        List<Period> periods = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) periods.add(period(day, groups.get(day)));
        return periods;
    }

    private static List<Period> months(List<InvoiceFacts> invoices, LocalDateTime from, LocalDateTime to, LocalDate today) {
        Map<YearMonth, List<InvoiceFacts>> groups = invoices.stream()
                .collect(Collectors.groupingBy(i -> YearMonth.from(i.createdAt()), LinkedHashMap::new, Collectors.toList()));
        YearMonth last = YearMonth.from(lastDay(to, today));
        YearMonth first = from != null ? YearMonth.from(from) : last.minusMonths(MIN_MONTHS - 1L);
        for (YearMonth month : groups.keySet()) {
            if (month.isBefore(first)) first = month;
            if (month.isAfter(last)) last = month;
        }
        List<Period> periods = new ArrayList<>();
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            periods.add(period(month.atDay(1), groups.get(month)));
        }
        return periods;
    }

    private static Period period(LocalDate start, List<InvoiceFacts> invoices) {
        List<InvoiceFacts> content = invoices == null ? List.of() : invoices;
        return new Period(start, content.size(), billed(content), paid(content));
    }
}
