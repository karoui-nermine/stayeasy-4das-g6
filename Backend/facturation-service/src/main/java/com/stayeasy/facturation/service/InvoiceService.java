package com.stayeasy.facturation.service;

import com.stayeasy.facturation.client.CustomerDirectory;
import com.stayeasy.facturation.client.ReservationGateway;
import com.stayeasy.facturation.dto.*;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.InvoiceLine;
import com.stayeasy.facturation.entity.InvoiceStatus;
import com.stayeasy.facturation.entity.PromoCode;
import com.stayeasy.facturation.entity.LineType;
import com.stayeasy.facturation.exception.*;
import com.stayeasy.facturation.mapper.InvoiceMapper;
import com.stayeasy.facturation.payment.PaymentGateway;
import com.stayeasy.facturation.repository.InvoiceLineRepository;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.security.IdentityProvider;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class InvoiceService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceService.class);
    private static final String ROLE_OWNER = "PROPRIETAIRE";
    private static final String ROLE_GUEST = "VOYAGEUR_ETUDIANT";
    private static final int MAX_PAGE_SIZE = 100;

    public record InvoiceCreationResult(InvoiceResponse invoice, boolean created) {
    }

    /** Un total nul ne pourrait pas être payé chez Mollie. */
    private static final BigDecimal MIN_PROMO_TOTAL = BigDecimal.ONE;

    private final InvoiceRepository repository;
    private final InvoiceLineRepository lineRepository;
    private final InvoiceMapper mapper;
    private final EventPublisher events;
    private final ReservationGateway reservationGateway;
    private final InvoiceNumberGenerator numberGenerator;
    private final IdentityProvider identityProvider;
    private final PaymentGateway paymentGateway;
    private final InvoiceMailService mailService;
    private final BigDecimal taxRate;
    private final BigDecimal serviceFeeRate;
    private final BigDecimal serviceFeeFixed;
    private final Duration paymentDelay;
    private final CustomerDirectory customerDirectory;
    private final PromoCodeService promoCodes;
    private final int dueDays;
    private final int maxLines;
    private final Set<String> allowedCurrencies;
    private final String mollieCurrency;
    private final BigDecimal tndToEurRate;

    @Autowired
    public InvoiceService(InvoiceRepository repository,
                          InvoiceLineRepository lineRepository,
                          InvoiceMapper mapper,
                          EventPublisher events,
                          ReservationGateway reservationGateway,
                          InvoiceNumberGenerator numberGenerator,
                          IdentityProvider identityProvider,
                          PaymentGateway paymentGateway,
                          InvoiceMailService mailService,
                          CustomerDirectory customerDirectory,
                          PromoCodeService promoCodes,
                          @Value("${app.invoice.tax-rate:0.19}") BigDecimal taxRate,
                          @Value("${app.invoice.service-fee-rate:0}") BigDecimal serviceFeeRate,
                          @Value("${app.invoice.service-fee-fixed:0}") BigDecimal serviceFeeFixed,
                          @Value("${app.invoice.payment-delay:48h}") Duration paymentDelay,
                          @Value("${app.invoice.due-days:7}") int dueDays,
                          @Value("${app.invoice.max-lines:20}") int maxLines,
                          @Value("${app.invoice.allowed-currencies:TND}") String allowedCurrencies,
                          @Value("${mollie.currency:EUR}") String mollieCurrency,
                          @Value("${app.payment.tnd-to-eur-rate:0.30}") BigDecimal tndToEurRate) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.mapper = mapper;
        this.events = events;
        this.reservationGateway = reservationGateway;
        this.numberGenerator = numberGenerator;
        this.identityProvider = identityProvider;
        this.paymentGateway = paymentGateway;
        this.mailService = mailService;
        this.customerDirectory = customerDirectory;
        this.promoCodes = promoCodes;
        this.taxRate = taxRate != null ? taxRate : BigDecimal.ZERO;
        this.serviceFeeRate = serviceFeeRate != null ? serviceFeeRate : BigDecimal.ZERO;
        this.serviceFeeFixed = serviceFeeFixed != null ? serviceFeeFixed : BigDecimal.ZERO;
        this.paymentDelay = (paymentDelay != null && !paymentDelay.isNegative() && !paymentDelay.isZero())
                ? paymentDelay
                : Duration.ofDays(dueDays > 0 ? dueDays : 7);
        this.dueDays = dueDays > 0 ? dueDays : 7;
        this.maxLines = maxLines > 0 ? maxLines : 20;
        this.allowedCurrencies = parseCurrencies(allowedCurrencies);
        this.mollieCurrency = (mollieCurrency != null && !mollieCurrency.isBlank()) ? mollieCurrency.trim().toUpperCase(Locale.ROOT) : "EUR";
        this.tndToEurRate = tndToEurRate != null ? tndToEurRate : new BigDecimal("0.30");
    }

    /** Constructeur de compatibilité pour les tests unitaires existants. */
    public InvoiceService(InvoiceRepository repository,
                          InvoiceLineRepository lineRepository,
                          InvoiceMapper mapper,
                          EventPublisher events,
                          ReservationGateway reservationGateway,
                          InvoiceNumberGenerator numberGenerator,
                          IdentityProvider identityProvider,
                          PaymentGateway paymentGateway,
                          BigDecimal taxRate,
                          BigDecimal serviceFeeRate,
                          BigDecimal serviceFeeFixed,
                          int dueDays,
                          int maxLines,
                          String allowedCurrencies,
                          String mollieCurrency,
                          BigDecimal tndToEurRate) {
        this(repository, lineRepository, mapper, events, reservationGateway, numberGenerator, identityProvider,
                paymentGateway, null, null, null, taxRate, serviceFeeRate, serviceFeeFixed,
                Duration.ofDays(dueDays > 0 ? dueDays : 7), dueDays, maxLines,
                allowedCurrencies, mollieCurrency, tndToEurRate);
    }

    public PageResponse<InvoiceResponse> findAll(InvoiceStatus status,
                                                 String ownerId,
                                                 String userId,
                                                 LocalDateTime from,
                                                 LocalDateTime to,
                                                 BigDecimal minAmount,
                                                 BigDecimal maxAmount,
                                                 int page,
                                                 int size,
                                                 String sort) {
        String effectiveOwnerId = ownerId;
        String effectiveUserId = userId;

        if (identityProvider.isSecurityEnabled()) {
            String actorId = requireActorId();
            String role = requireActorRole();
            if (ROLE_OWNER.equals(role)) {
                effectiveOwnerId = actorId;
            } else if (ROLE_GUEST.equals(role)) {
                effectiveUserId = actorId;
            } else {
                throw new ForbiddenException("Rôle non autorisé : " + role);
            }
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, parseSort(sort));

        final String filterOwner = effectiveOwnerId;
        final String filterUser = effectiveUserId;
        final String filterEmail = identityProvider.isSecurityEnabled() ? identityProvider.getVerifiedEmail() : null;

        Specification<Invoice> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (filterOwner != null && !filterOwner.isBlank()) predicates.add(cb.equal(root.get("ownerId"), filterOwner));
            if (filterUser != null && !filterUser.isBlank()) {
                Predicate byId = cb.equal(root.get("userId"), filterUser);
                predicates.add(filterEmail == null ? byId : cb.or(byId,
                        cb.equal(cb.lower(root.get("customerEmail")), filterEmail.toLowerCase(Locale.ROOT))));
            }
            if (from != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            if (minAmount != null) predicates.add(cb.greaterThanOrEqualTo(root.get("totalAmount"), minAmount));
            if (maxAmount != null) predicates.add(cb.lessThanOrEqualTo(root.get("totalAmount"), maxAmount));
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Invoice> result = repository.findAll(spec, pageable);
        List<InvoiceResponse> content = result.getContent().stream().map(mapper::toResponse).toList();
        return new PageResponse<>(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    /** Toutes les factures visibles, sans pagination. */
    public List<InvoiceResponse> findAll(InvoiceStatus status, String ownerId, String userId) {
        List<InvoiceResponse> invoices = new ArrayList<>();
        PageResponse<InvoiceResponse> result;
        int page = 0;
        do {
            result = findAll(status, ownerId, userId, null, null, null, null, page++, MAX_PAGE_SIZE, "id,desc");
            invoices.addAll(result.getContent());
        } while (page < result.getTotalPages());
        return invoices;
    }

    public InvoiceStatsResponse getStats(String ownerId, LocalDateTime from, LocalDateTime to) {
        String effectiveOwnerId = ownerId;
        if (identityProvider.isSecurityEnabled()) {
            String actorId = requireActorId();
            String role = requireActorRole();
            if (ROLE_GUEST.equals(role)) {
                throw new ForbiddenException("Un voyageur ne peut pas consulter les statistiques globales");
            }
            if (ROLE_OWNER.equals(role)) {
                effectiveOwnerId = actorId;
            }
        }

        // Bornes explicites : PostgreSQL refuse un paramètre de date null non typé.
        LocalDateTime start = from != null ? from : LocalDateTime.of(1970, 1, 1, 0, 0);
        LocalDateTime end = to != null ? to : LocalDateTime.of(9999, 12, 31, 23, 59);

        Map<InvoiceStatus, Long> countByStatus = new EnumMap<>(InvoiceStatus.class);
        for (InvoiceStatus s : InvoiceStatus.values()) {
            countByStatus.put(s, 0L);
        }
        for (Object[] row : repository.countByStatusFiltered(effectiveOwnerId, start, end)) {
            countByStatus.put((InvoiceStatus) row[0], ((Number) row[1]).longValue());
        }

        Object[] sums = repository.sumAmountsFiltered(effectiveOwnerId, start, end);
        Object[] flatSums = (sums != null && sums.length == 1 && sums[0] instanceof Object[] inner) ? inner : sums;
        BigDecimal totalBilled = toBigDecimal(flatSums != null && flatSums.length > 0 ? flatSums[0] : null);
        BigDecimal totalPaid = toBigDecimal(flatSums != null && flatSums.length > 1 ? flatSums[1] : null);
        BigDecimal totalUnpaid = toBigDecimal(flatSums != null && flatSums.length > 2 ? flatSums[2] : null);

        List<InvoiceStatsResponse.MonthlyStat> monthly = new ArrayList<>();
        for (Object[] row : repository.sumByMonthFiltered(effectiveOwnerId, start, end)) {
            monthly.add(new InvoiceStatsResponse.MonthlyStat(
                    ((Number) row[0]).intValue(),
                    ((Number) row[1]).intValue(),
                    toBigDecimal(row[2]),
                    ((Number) row[3]).longValue()));
        }

        return new InvoiceStatsResponse(countByStatus, totalBilled, totalPaid, totalUnpaid, monthly);
    }

    public InvoiceResponse findById(Long id) {
        Invoice invoice = getEntity(id);
        checkReadAccess(invoice);
        return mapper.toResponse(invoice);
    }

    public Invoice getInvoiceEntityForPdf(Long id) {
        Invoice invoice = getEntity(id);
        checkReadAccess(invoice);
        return invoice;
    }

    public InvoiceResponse findByReservation(Long reservationId) {
        Invoice invoice = repository.findByReservationId(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable pour la réservation " + reservationId));
        checkReadAccess(invoice);
        return mapper.toResponse(invoice);
    }

    public InvoiceResponse create(InvoiceCreateRequest req) {
        return createWithIdempotency(req, null).invoice();
    }

    @Transactional
    public InvoiceCreationResult createWithIdempotency(InvoiceCreateRequest req, String idempotencyKey) {
        checkWriteRole();
        String normalizedKey = (idempotencyKey != null && !idempotencyKey.isBlank()) ? idempotencyKey.trim() : null;
        if (normalizedKey != null) {
            Optional<Invoice> existing = repository.findByIdempotencyKey(normalizedKey);
            if (existing.isPresent()) {
                return new InvoiceCreationResult(mapper.toResponse(existing.get()), false);
            }
        }
        if (identityProvider.isSecurityEnabled()) {
            String actorId = requireActorId();
            if (req.getOwnerId() != null && !req.getOwnerId().equals(actorId)) {
                throw new ForbiddenException("Vous ne pouvez créer une facture que pour votre propre compte propriétaire");
            }
            req.setOwnerId(actorId);
        }
        if (req.getReservationId() != null && repository.existsByReservationId(req.getReservationId())) {
            throw new ConflictException("Une facture existe déjà pour la réservation " + req.getReservationId());
        }

        String currency = (req.getCurrency() != null && !req.getCurrency().isBlank())
                ? req.getCurrency().trim().toUpperCase()
                : "TND";
        validateCurrency(currency);

        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(numberGenerator.nextNumber());
        invoice.setIdempotencyKey(normalizedKey);
        invoice.setReservationId(req.getReservationId());
        invoice.setUserId(req.getUserId());
        invoice.setOwnerId(req.getOwnerId());
        invoice.setCustomerName(req.getCustomerName());
        invoice.setCustomerEmail(req.getCustomerEmail());
        invoice.setCurrency(currency);
        invoice.setStatus(InvoiceStatus.ISSUED);
        LocalDateTime now = LocalDateTime.now();
        if (req.getDueDate() != null) {
            if (req.getDueDate().isBefore(now)) {
                throw new BadRequestException("dueDate ne peut pas être dans le passé");
            }
            invoice.setDueDate(req.getDueDate());
        } else {
            invoice.setDueDate(now.plus(paymentDelay));
        }
        invoice.setExpiresAt(req.getExpiresAt() != null ? req.getExpiresAt() : invoice.getDueDate());
        invoice.setPaymentUrl("http://localhost:3000/#pay-" + invoice.getInvoiceNumber());

        if (req.getLines() != null) {
            validateMaxLines(req.getLines().size());
            for (InvoiceLineRequest lineReq : req.getLines()) {
                ensureNoDuplicateItemLine(invoice, lineReq.getDescription(), lineReq.getUnitPrice(), null);
                InvoiceLine line = mapper.toLineEntity(lineReq);
                line.setLineType(LineType.ITEM);
                line.setInvoice(invoice);
                invoice.getLines().add(line);
            }
        }
        invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
        applyDiscount(invoice, req.getDiscountAmount(), req.getDiscountPercent());
        invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);

        try {
            Invoice saved = repository.save(invoice);
            events.publishSafely("invoice.created", createdEvent(saved));
            return new InvoiceCreationResult(mapper.toResponse(saved), true);
        } catch (DataIntegrityViolationException e) {
            if (normalizedKey != null) {
                Optional<Invoice> existing = repository.findByIdempotencyKey(normalizedKey);
                if (existing.isPresent()) {
                    return new InvoiceCreationResult(mapper.toResponse(existing.get()), false);
                }
            }
            throw e;
        }
    }

    @Transactional
    public InvoiceResponse update(Long id, InvoiceUpdateRequest req) {
        checkWriteRole();
        Invoice invoice = getEntity(id);
        checkOwnerAccess(invoice);
        ensureEditable(invoice);
        if (invoice.getPromoCode() != null && (req.getDiscountAmount() != null || req.getDiscountPercent() != null)) {
            throw new ConflictException("Retire d'abord le code promo " + invoice.getPromoCode() + " pour saisir une remise");
        }

        if (req.getOwnerId() != null && !identityProvider.isSecurityEnabled()) {
            invoice.setOwnerId(req.getOwnerId());
        }
        if (req.getCustomerName() != null && !req.getCustomerName().isBlank()) {
            invoice.setCustomerName(req.getCustomerName());
        }
        if (req.getCurrency() != null && !req.getCurrency().isBlank()) {
            String currency = req.getCurrency().trim().toUpperCase();
            validateCurrency(currency);
            invoice.setCurrency(currency);
        }
        if (req.getDueDate() != null) invoice.setDueDate(req.getDueDate());
        if (req.getExpiresAt() != null) invoice.setExpiresAt(req.getExpiresAt());
        if (req.getLines() != null) {
            validateMaxLines(req.getLines().size());
            invoice.clearLines(taxRate);
            repository.flush();
            for (InvoiceLineRequest lineReq : req.getLines()) {
                ensureNoDuplicateItemLine(invoice, lineReq.getDescription(), lineReq.getUnitPrice(), null);
                InvoiceLine line = mapper.toLineEntity(lineReq);
                line.setLineType(LineType.ITEM);
                line.setInvoice(invoice);
                invoice.getLines().add(line);
            }
        }
        recalculate(invoice);
        if (req.getDiscountAmount() != null || req.getDiscountPercent() != null) {
            applyDiscount(invoice, req.getDiscountAmount(), req.getDiscountPercent());
            recalculate(invoice);
        }
        return mapper.toResponse(repository.save(invoice));
    }

    @Transactional
    public void delete(Long id) {
        checkWriteRole();
        Invoice invoice = getEntity(id);
        checkOwnerAccess(invoice);
        if (invoice.getStatus() == InvoiceStatus.PAID || invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException("Suppression impossible : une facture " + invoice.getStatus() + " ne peut pas être supprimée");
        }
        repository.delete(invoice);
    }

    public List<InvoiceLineResponse> getLines(Long invoiceId) {
        Invoice invoice = getEntity(invoiceId);
        checkReadAccess(invoice);
        return lineRepository.findByInvoiceIdOrderByIdAsc(invoiceId).stream()
                .map(mapper::toLineResponse)
                .toList();
    }

    @Transactional
    public InvoiceLineResponse addLine(Long invoiceId, InvoiceLineRequest req) {
        checkWriteRole();
        Invoice invoice = getEntity(invoiceId);
        checkOwnerAccess(invoice);
        ensureEditable(invoice);

        long currentItemCount = invoice.getLines().stream().filter(l -> l.getLineType() == LineType.ITEM).count();
        validateMaxLines((int) currentItemCount + 1);
        ensureNoDuplicateItemLine(invoice, req.getDescription(), req.getUnitPrice(), null);

        InvoiceLine line = mapper.toLineEntity(req);
        line.setLineType(LineType.ITEM);
        line.setInvoice(invoice);
        invoice.getLines().add(line);
        recalculate(invoice);

        Invoice saved = repository.save(invoice);
        InvoiceLine persisted = saved.getLines().stream()
                .filter(l -> l.getLineType() == LineType.ITEM)
                .reduce((first, second) -> second)
                .orElse(line);
        return mapper.toLineResponse(persisted);
    }

    @Transactional
    public InvoiceLineResponse updateLine(Long invoiceId, Long lineId, InvoiceLineRequest req) {
        checkWriteRole();
        Invoice invoice = getEntity(invoiceId);
        checkOwnerAccess(invoice);
        ensureEditable(invoice);

        InvoiceLine line = invoice.getLines().stream()
                .filter(l -> l.getId().equals(lineId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ligne introuvable : " + lineId));
        if (line.getLineType() != LineType.ITEM) {
            throw new ConflictException("Les lignes automatiques (" + line.getLineType() + ") ne sont pas modifiables manuellement");
        }
        ensureNoDuplicateItemLine(invoice, req.getDescription(), req.getUnitPrice(), lineId);

        line.setDescription(req.getDescription());
        line.setQuantity(req.getQuantity());
        line.setUnitPrice(req.getUnitPrice());
        line.computeLineTotal();
        recalculate(invoice);
        repository.save(invoice);
        return mapper.toLineResponse(line);
    }

    @Transactional
    public void deleteLine(Long invoiceId, Long lineId) {
        checkWriteRole();
        Invoice invoice = getEntity(invoiceId);
        checkOwnerAccess(invoice);
        ensureEditable(invoice);

        InvoiceLine line = invoice.getLines().stream()
                .filter(l -> l.getId().equals(lineId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ligne introuvable : " + lineId));
        if (line.getLineType() != LineType.ITEM) {
            throw new ConflictException("Les lignes automatiques (" + line.getLineType() + ") ne sont pas supprimables manuellement");
        }

        invoice.getLines().remove(line);
        line.setInvoice(null);
        recalculate(invoice);
        repository.save(invoice);
    }

    /** Scénario 1 (OpenFeign + Resilience4j) : récupère la réservation via Eureka et crée la facture et ses lignes. */
    @Transactional
    public InvoiceResponse createFromReservation(Long reservationId) {
        checkWriteRole();
        if (repository.existsByReservationId(reservationId)) {
            throw new ConflictException("Une facture existe déjà pour la réservation " + reservationId);
        }
        ReservationDto reservation = reservationGateway.getReservation(reservationId);
        if (identityProvider.isSecurityEnabled()) {
            String actorId = requireActorId();
            if (reservation.getOwnerId() != null && !reservation.getOwnerId().equals(actorId)) {
                throw new ForbiddenException("Accès refusé à la réservation d'un autre propriétaire");
            }
        }
        Invoice invoice = mapper.fromReservationDto(reservation, numberGenerator.nextNumber(), taxRate, dueDays);
        completeCustomerEmail(invoice);
        invoice.setDueDate(LocalDateTime.now().plus(paymentDelay));
        invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.created", createdEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Bonus : duplique une facture (même PAID ou CANCELLED) vers une nouvelle facture ISSUED. */
    @Transactional
    public InvoiceResponse duplicate(Long id) {
        checkWriteRole();
        Invoice source = getEntity(id);
        checkOwnerAccess(source);

        Invoice copy = new Invoice();
        copy.setInvoiceNumber(numberGenerator.nextNumber());
        copy.setUserId(source.getUserId());
        copy.setOwnerId(source.getOwnerId());
        copy.setCustomerName(source.getCustomerName());
        copy.setCustomerEmail(source.getCustomerEmail());
        copy.setCurrency(source.getCurrency());
        copy.setStatus(InvoiceStatus.ISSUED);
        copy.setDueDate(LocalDateTime.now().plusDays(dueDays));
        copy.setExpiresAt(copy.getDueDate());
        copy.setPaymentUrl("http://localhost:3000/#pay-" + copy.getInvoiceNumber());

        for (InvoiceLine srcLine : source.getLines()) {
            if (srcLine.getLineType() == LineType.ITEM) {
                InvoiceLine line = new InvoiceLine();
                line.setLineType(LineType.ITEM);
                line.setDescription(srcLine.getDescription());
                line.setQuantity(srcLine.getQuantity());
                line.setUnitPrice(srcLine.getUnitPrice());
                line.setInvoice(copy);
                copy.getLines().add(line);
            }
        }
        copy.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
        Invoice saved = repository.save(copy);
        events.publishSafely("invoice.created", createdEvent(saved));
        return mapper.toResponse(saved);
    }

    /** Bonus : marque une facture comme envoyée (refusé 409 si CANCELLED). */
    @Transactional
    public InvoiceResponse markSent(Long id) {
        checkWriteRole();
        Invoice invoice = getEntity(id);
        checkOwnerAccess(invoice);
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException("Impossible de marquer comme envoyée une facture CANCELLED");
        }
        invoice.setSentAt(LocalDateTime.now());
        return mapper.toResponse(repository.save(invoice));
    }

    /** Applique un code promo : un seul par facture, avant le paiement. */
    @Transactional
    public InvoiceResponse applyPromoCode(Long id, String code) {
        Invoice invoice = getEntity(id);
        checkReadAccess(invoice);
        ensurePayable(invoice);
        if (invoice.getPromoCode() != null) {
            throw new ConflictException("Cette facture a déjà le code promo " + invoice.getPromoCode());
        }
        if (invoice.getDiscountPercent() != null
                || (invoice.getDiscountAmount() != null && invoice.getDiscountAmount().signum() > 0)) {
            throw new ConflictException("Cette facture a déjà une remise : elle ne peut pas recevoir de code promo");
        }
        PromoCode promo = promoCodes.reserve(code, invoice);
        invoice.setPromoCode(promo.getCode());
        recalculate(invoice);
        closeOpenPayment(invoice);
        return mapper.toResponse(repository.saveAndFlush(invoice));
    }

    /** Retire le code promo : la remise disparaît et l'utilisation est rendue. */
    @Transactional
    public InvoiceResponse removePromoCode(Long id) {
        Invoice invoice = getEntity(id);
        checkReadAccess(invoice);
        ensurePayable(invoice);
        if (invoice.getPromoCode() == null) {
            throw new ConflictException("Cette facture n'a pas de code promo");
        }
        invoice.setPromoCode(null);
        invoice.setDiscountAmount(BigDecimal.ZERO);
        recalculate(invoice);
        closeOpenPayment(invoice);
        return mapper.toResponse(repository.saveAndFlush(invoice));
    }

    private void ensurePayable(Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.ISSUED
                || (invoice.getDueDate() != null && !invoice.getDueDate().isAfter(LocalDateTime.now()))) {
            throw new ConflictException("Cette facture n'est plus à payer : son code promo ne peut pas changer");
        }
    }

    private static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    /** Recalcule les montants. La remise d'un code promo ou d'un pourcentage suit toujours le sous-total. */
    private void recalculate(Invoice invoice) {
        // Lu avant le calcul : une requête au milieu enregistrerait une ligne de taxe provisoire.
        PromoCode promo = invoice.getPromoCode() == null ? null : promoCodes.get(invoice.getPromoCode());
        invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
        if (promo == null) {
            if (invoice.getDiscountPercent() != null) {
                invoice.setDiscountAmount(percentOf(invoice.getSubtotal(), invoice.getDiscountPercent()));
                invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
            }
            return;
        }
        invoice.setDiscountAmount(promo.discountOn(invoice.getSubtotal()));
        invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
        if (invoice.getTotalAmount().compareTo(MIN_PROMO_TOTAL) < 0) {
            throw new ConflictException("Avec le code promo " + invoice.getPromoCode() + ", le total serait inférieur à 1 "
                    + invoice.getCurrency() + " : ce code n'est pas possible sur cette facture");
        }
    }

    /** Un paiement ouvert à l'ancien montant ne doit plus pouvoir être payé. */
    private void closeOpenPayment(Invoice invoice) {
        String paymentId = invoice.getGatewayPaymentRef();
        if (paymentId == null || paymentId.isBlank()) return;
        String status = paymentGateway.getPayment(paymentId).status();
        if ("paid".equalsIgnoreCase(status)) {
            throw new ConflictException("Le paiement a déjà été effectué chez Mollie : vérifiez le paiement");
        }
        boolean finished = Set.of("canceled", "expired", "failed").contains(String.valueOf(status).toLowerCase(Locale.ROOT));
        if (!finished && !paymentGateway.cancelPayment(paymentId)) {
            throw new ConflictException("Un paiement Mollie est déjà ouvert pour cette facture : termine-le, "
                    + "ou attends son expiration avant de changer son montant");
        }
        invoice.setGatewayPaymentRef(null);
        invoice.setPaymentLink(null);
        invoice.setPaymentAttemptedAt(null);
    }

    /** Passe une facture de ISSUED à PAID. */
    @Transactional
    public InvoiceResponse pay(Long id, String paymentRef) {
        checkWriteRole();
        Invoice invoice = getEntity(id);
        checkOwnerAccess(invoice);
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Transition invalide : une facture " + invoice.getStatus() + " ne peut pas être payée");
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(LocalDateTime.now());
        invoice.setPaymentRef(paymentRef != null && !paymentRef.isBlank()
                ? paymentRef
                : "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        Invoice saved = repository.save(invoice);
        publishPayment("invoice.paid", saved);
        return mapper.toResponse(saved);
    }

    /** Crée (ou réutilise si non expiré) un paiement en ligne Mollie pour une facture ISSUED. */
    @Transactional
    public OnlinePaymentResponse payOnline(Long id) {
        Invoice invoice = getEntity(id);
        checkReadAccess(invoice);
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Paiement en ligne refusé : la facture est au statut " + invoice.getStatus());
        }
        BigDecimal gatewayAmount = convertForGateway(invoice.getTotalAmount(), invoice.getCurrency());
        LocalDateTime linkExpiryLimit = invoice.getDueDate() != null
                ? invoice.getDueDate()
                : LocalDateTime.now().plus(paymentDelay);
        if (invoice.getPaymentLink() != null && invoice.getGatewayPaymentRef() != null
                && invoice.getPaymentAttemptedAt() != null
                && invoice.getPaymentAttemptedAt().plusMinutes(15).isAfter(LocalDateTime.now())
                && LocalDateTime.now().isBefore(linkExpiryLimit)
                && isPaymentStillOpen(invoice.getGatewayPaymentRef(), gatewayAmount)) {
            return new OnlinePaymentResponse(
                    invoice.getId(), invoice.getInvoiceNumber(), invoice.getPaymentProvider(),
                    invoice.getGatewayPaymentRef(), invoice.getPaymentLink(), mollieCurrency, gatewayAmount);
        }

        PaymentGateway.CreatePaymentResult result = paymentGateway.createPayment(
                invoice.getInvoiceNumber(), gatewayAmount, mollieCurrency, "Facture " + invoice.getInvoiceNumber());
        invoice.setPaymentProvider("MOLLIE");
        invoice.setGatewayPaymentRef(result.paymentId());
        invoice.setPaymentLink(result.checkoutUrl());
        invoice.setPaymentAttemptedAt(LocalDateTime.now());
        repository.save(invoice);

        return new OnlinePaymentResponse(
                invoice.getId(), invoice.getInvoiceNumber(), "MOLLIE",
                result.paymentId(), result.checkoutUrl(), mollieCurrency, gatewayAmount);
    }

    /** Un lien refusé, abandonné, expiré ou dont le montant a changé ne doit pas être réutilisé. */
    private boolean isPaymentStillOpen(String paymentId, BigDecimal expectedAmount) {
        PaymentGateway.PaymentDetails details = paymentGateway.getPayment(paymentId);
        if ("paid".equalsIgnoreCase(details.status())) {
            throw new ConflictException("Le paiement a déjà été effectué chez Mollie : vérifiez le paiement");
        }
        return "open".equalsIgnoreCase(details.status())
                && details.amount() != null && details.amount().compareTo(expectedAmount) == 0;
    }

    /** Webhook Mollie : ne fait aucune confiance au payload, vérifie via GET /payments/{id}. */
    @Transactional
    public void handleMollieWebhook(String paymentId) {
        if (paymentId == null || paymentId.isBlank()) {
            log.warn("Webhook Mollie ignoré : identifiant de paiement manquant");
            return;
        }
        Optional<Invoice> opt = repository.findByGatewayPaymentRef(paymentId.trim());
        if (opt.isEmpty()) {
            log.warn("Webhook Mollie ignoré : aucune facture associée à gatewayPaymentRef={}", paymentId);
            return;
        }
        verifyMolliePaymentInternal(opt.get(), paymentId.trim());
    }

    /** Vérification manuelle d'un paiement Mollie par son identifiant. */
    @Transactional
    public InvoiceResponse verifyMolliePayment(String paymentId) {
        Invoice invoice = repository.findByGatewayPaymentRef(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aucune facture associée au paiement : " + paymentId));
        checkReadAccess(invoice);
        return mapper.toResponse(verifyMolliePaymentInternal(invoice, paymentId));
    }

    private Invoice verifyMolliePaymentInternal(Invoice invoice, String paymentId) {
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            log.info("Vérification Mollie ignorée (facture {} déjà PAID)", invoice.getInvoiceNumber());
            return invoice;
        }
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            log.warn("Vérification Mollie ignorée (facture {} CANCELLED)", invoice.getInvoiceNumber());
            return invoice;
        }

        PaymentGateway.PaymentDetails details = paymentGateway.getPayment(paymentId);
        invoice.setGatewayPaymentStatus(details.status());
        BigDecimal expectedAmount = convertForGateway(invoice.getTotalAmount(), invoice.getCurrency());
        boolean statusOk = "paid".equalsIgnoreCase(details.status());
        boolean currencyOk = mollieCurrency.equalsIgnoreCase(details.currency());
        boolean amountOk = details.amount() != null && details.amount().compareTo(expectedAmount) == 0;
        boolean metadataOk = invoice.getInvoiceNumber().equals(details.invoiceNumber());

        if (statusOk && currencyOk && amountOk && metadataOk) {
            invoice.setStatus(InvoiceStatus.PAID);
            invoice.setPaymentRef(paymentId);
            invoice.setPaidAt(LocalDateTime.now());
            Invoice saved = repository.save(invoice);
            log.info("Facture {} marquée PAID via Mollie (paymentId={})", saved.getInvoiceNumber(), paymentId);
            publishPayment("invoice.paid", saved);
            return saved;
        }
        log.info("Paiement Mollie {} non finalisé pour facture {} : status={}, currency={}, amount={}, metadata={}",
                paymentId, invoice.getInvoiceNumber(), details.status(), details.currency(),
                details.amount(), details.invoiceNumber());
        return invoice;
    }

    private BigDecimal convertForGateway(BigDecimal amount, String invoiceCurrency) {
        BigDecimal base = amount != null ? amount : BigDecimal.ZERO;
        if (!mollieCurrency.equalsIgnoreCase(invoiceCurrency) && "TND".equalsIgnoreCase(invoiceCurrency) && "EUR".equalsIgnoreCase(mollieCurrency)) {
            return base.multiply(tndToEurRate).setScale(2, RoundingMode.HALF_UP);
        }
        return base.setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    public InvoiceResponse verify(Long id) {
        return pay(id, null);
    }

    /** Passe une facture de ISSUED à CANCELLED avec un motif obligatoire. */
    @Transactional
    public InvoiceResponse cancel(Long id, String reason) {
        checkWriteRole();
        if (reason == null || reason.isBlank()) {
            throw new BadRequestException("Le motif d'annulation est obligatoire");
        }
        Invoice invoice = getEntity(id);
        checkOwnerAccess(invoice);
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Transition invalide : une facture " + invoice.getStatus() + " ne peut pas être annulée");
        }
        invoice.setStatus(InvoiceStatus.CANCELLED);
        invoice.setCancelledAt(LocalDateTime.now());
        invoice.setCancelReason(reason.trim());
        Invoice saved = repository.save(invoice);
        events.publishSafely("invoice.cancelled", paymentEvent(saved));
        return mapper.toResponse(saved);
    }

    @Transactional
    public InvoiceResponse updateStatus(Long id, InvoiceStatusUpdateRequest req) {
        if (req.getStatus() == InvoiceStatus.PAID) {
            return pay(id, req.getPaymentRef());
        }
        if (req.getStatus() == InvoiceStatus.CANCELLED) {
            return cancel(id, "CANCELLED_BY_USER");
        }
        throw new ConflictException("Transition invalide vers le statut " + req.getStatus());
    }

    /** Scénario 2 (RabbitMQ) : écoute reservation.confirmed, crée la facture + lignes sans doublon et publie invoice.created. */
    @Transactional
    public void onReservationConfirmed(Long reservationId, Map<String, Object> message) {
        if (repository.existsByReservationId(reservationId)) {
            return;
        }
        try {
            Invoice invoice = mapper.fromReservationEvent(
                    reservationId, message, numberGenerator.nextNumber(), taxRate, dueDays);
            completeCustomerEmail(invoice);
            invoice.setDueDate(LocalDateTime.now().plus(paymentDelay));
            invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
            Invoice saved = repository.save(invoice);
            events.publish("invoice.created", createdEvent(saved));
        } catch (DataIntegrityViolationException ignored) {
        }
    }

    @Transactional
    public void onReservationRequested(Long reservationId, Map<String, Object> message) {
        if (repository.existsByReservationId(reservationId)) {
            return;
        }
        try {
            Invoice invoice = mapper.fromReservationEvent(
                    reservationId, message, numberGenerator.nextNumber(), taxRate, dueDays);
            completeCustomerEmail(invoice);
            invoice.setDueDate(LocalDateTime.now().plus(paymentDelay));
            invoice.recalculateAmounts(taxRate, serviceFeeRate, serviceFeeFixed);
            Invoice saved = repository.save(invoice);
            events.publishSafely("invoice.created", createdEvent(saved));
        } catch (DataIntegrityViolationException ignored) {
        }
    }

    /**
     * Les dates de la réservation ont changé : la facture à payer suit le nouveau prix, remise comprise.
     * reservation-service refuse déjà le changement si la facture est payée ; si un paiement s'ouvre entre-temps,
     * l'erreur envoie le message dans la file des messages en erreur, d'où il peut être rejoué.
     */
    @Transactional
    public void onReservationUpdated(Long reservationId, Map<String, Object> message) {
        Invoice invoice = repository.findByReservationId(reservationId).orElse(null);
        if (invoice == null || invoice.getStatus() != InvoiceStatus.ISSUED) {
            log.info("Réservation {} modifiée : aucune facture à payer à recalculer", reservationId);
            return;
        }
        closeOpenPayment(invoice);
        if (!mapper.updateStay(invoice, message, taxRate)) {
            log.warn("Réservation {} modifiée : la facture {} n'a plus de ligne de séjour, montant inchangé",
                    reservationId, invoice.getInvoiceNumber());
            return;
        }
        recalculate(invoice);
        repository.save(invoice);
        log.info("Facture {} recalculée : {} {}", invoice.getInvoiceNumber(), invoice.getTotalAmount(), invoice.getCurrency());
    }

    /** Réaction idempotente à reservation.cancelled, sans publier d'événement en retour. */
    @Transactional
    public void onReservationCancelled(Long reservationId, String reason) {
        repository.findByReservationId(reservationId).ifPresent(i -> {
            if (i.getStatus() == InvoiceStatus.ISSUED) {
                i.setStatus(InvoiceStatus.CANCELLED);
                i.setCancelledAt(LocalDateTime.now());
                i.setCancelReason("RESERVATION_CANCELLED");
                repository.save(i);
            } else if (i.getStatus() == InvoiceStatus.PAID && !i.isRefundRequired()) {
                i.setRefundRequired(true);
                repository.save(i);
            }
        });
    }

    public Map<String, Object> simulateReservationConfirmed(ReservationConfirmedEventRequest req) {
        if (!req.getEndDate().isAfter(req.getStartDate())) {
            throw new BadRequestException("endDate doit être strictement postérieure à startDate");
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("reservationId", req.getReservationId());
        payload.put("userId", req.getUserId());
        payload.put("totalPrice", req.getTotalPrice());
        payload.put("roomId", req.getRoomId());
        payload.put("startDate", req.getStartDate().toString());
        payload.put("endDate", req.getEndDate().toString());
        if (req.getCustomerName() != null) payload.put("customerName", req.getCustomerName());
        if (req.getCustomerEmail() != null) payload.put("customerEmail", req.getCustomerEmail());
        if (req.getOwnerId() != null) payload.put("ownerId", req.getOwnerId());
        try {
            events.publish("reservation.confirmed", payload);
        } catch (Exception e) {
            throw new ServiceUnavailableException("RabbitMQ indisponible : " + e.getMessage());
        }
        return payload;
    }

    /** Déclenche manuellement le contrôle des factures échues (réservé propriétaire/admin si sécurité active). */
    public OverdueCheckSummary runOverdueCheck() {
        checkAdminOrOwner();
        return runOverdueCheckInternal();
    }

    /** Envoie un email de test SMTP (réservé propriétaire/admin si sécurité active). */
    public String sendTestMail(String to) {
        checkAdminOrOwner();
        if (mailService == null) {
            throw new IllegalStateException("Service mail indisponible");
        }
        return mailService.sendTestMail(to);
    }

    /** Traitement planifié et idempotent des factures ISSUED échues + rattrapage des emails en échec (max 3). */
    public OverdueCheckSummary runOverdueCheckInternal() {
        int cancelledCount = 0;
        int paidDetectedCount = 0;
        int emailsSentCount = 0;
        int errorCount = 0;

        List<Invoice> overdue = repository.findByStatusAndDueDateBefore(InvoiceStatus.ISSUED, LocalDateTime.now());
        for (Invoice invoice : overdue) {
            try {
                if (invoice.getGatewayPaymentRef() != null && !invoice.getGatewayPaymentRef().isBlank()) {
                    PaymentGateway.PaymentDetails details;
                    try {
                        details = paymentGateway.getPayment(invoice.getGatewayPaymentRef());
                    } catch (ServiceUnavailableException e) {
                        log.warn("Mollie indisponible pour facture {} : annulation reportée", invoice.getInvoiceNumber());
                        errorCount++;
                        continue;
                    }
                    BigDecimal expectedAmount = convertForGateway(invoice.getTotalAmount(), invoice.getCurrency());
                    boolean statusOk = "paid".equalsIgnoreCase(details.status());
                    boolean currencyOk = mollieCurrency.equalsIgnoreCase(details.currency());
                    boolean amountOk = details.amount() != null && details.amount().compareTo(expectedAmount) == 0;
                    boolean metadataOk = invoice.getInvoiceNumber().equals(details.invoiceNumber());
                    if (statusOk && currencyOk && amountOk && metadataOk) {
                        invoice.setStatus(InvoiceStatus.PAID);
                        invoice.setPaymentRef(invoice.getGatewayPaymentRef());
                        invoice.setPaidAt(LocalDateTime.now());
                        publishPayment("invoice.paid", repository.save(invoice));
                        paidDetectedCount++;
                        continue;
                    }
                }

                invoice.setStatus(InvoiceStatus.CANCELLED);
                invoice.setCancelledAt(LocalDateTime.now());
                invoice.setCancelReason("NON_PAYEE");
                Invoice saved = repository.save(invoice);
                cancelledCount++;
                publishPayment("invoice.failed", saved);

                if (trySendCancellationMail(saved)) {
                    emailsSentCount++;
                }
            } catch (OptimisticLockingFailureException e) {
                log.info("Conflit optimiste ignoré pour la facture {} (déjà traitée)", invoice.getInvoiceNumber());
            } catch (Exception e) {
                log.warn("Erreur lors du traitement de la facture échue {} : {}", invoice.getInvoiceNumber(), e.getMessage());
                errorCount++;
            }
        }

        for (Invoice pendingMail : repository.findCancelledPendingEmail()) {
            try {
                if (trySendCancellationMail(pendingMail)) {
                    emailsSentCount++;
                }
            } catch (OptimisticLockingFailureException e) {
                log.info("Conflit optimiste ignoré lors du rattrapage email pour {}", pendingMail.getInvoiceNumber());
            }
        }

        return new OverdueCheckSummary(cancelledCount, paidDetectedCount, emailsSentCount, errorCount);
    }

    /** La réservation ne contient pas d'email : on le prend dans le profil du voyageur. */
    private void completeCustomerEmail(Invoice invoice) {
        if (customerDirectory != null && (invoice.getCustomerEmail() == null || invoice.getCustomerEmail().isBlank())) {
            invoice.setCustomerEmail(customerDirectory.findEmail(invoice.getUserId()));
        }
    }

    private boolean trySendCancellationMail(Invoice invoice) {
        if (mailService == null || !mailService.isEnabled() || invoice.getCancellationMailSentAt() != null
                || invoice.getCancellationMailAttempts() >= 3
                || invoice.getCustomerEmail() == null || invoice.getCustomerEmail().isBlank()) {
            return false;
        }
        invoice.setCancellationMailAttempts(invoice.getCancellationMailAttempts() + 1);
        boolean sent = mailService.sendCancellationEmail(invoice);
        if (sent) {
            invoice.setCancellationMailSentAt(LocalDateTime.now());
        }
        repository.save(invoice);
        return sent;
    }

    private void checkAdminOrOwner() {
        if (!identityProvider.isSecurityEnabled()) return;
        requireActorId();
        String role = requireActorRole();
        if (!ROLE_OWNER.equals(role) && !"ADMIN".equals(role)) {
            throw new ForbiddenException("Accès refusé : réservé au propriétaire ou à l'administrateur");
        }
    }

    private void validateCurrency(String currency) {
        if (!allowedCurrencies.contains(currency)) {
            throw new BadRequestException("Devise non autorisée : " + currency + " (autorisées : " + allowedCurrencies + ")");
        }
    }

    private void validateMaxLines(int itemLinesCount) {
        if (itemLinesCount > maxLines) {
            throw new BadRequestException("Nombre maximal de lignes ITEM dépassé (" + itemLinesCount + " > " + maxLines + ")");
        }
    }

    private void ensureNoDuplicateItemLine(Invoice invoice, String description, BigDecimal unitPrice, Long ignoreLineId) {
        if (description == null || unitPrice == null) return;
        String normDesc = description.trim().toLowerCase(Locale.ROOT);
        boolean exists = invoice.getLines().stream()
                .filter(l -> l.getLineType() == LineType.ITEM)
                .filter(l -> ignoreLineId == null || !Objects.equals(l.getId(), ignoreLineId))
                .anyMatch(l -> l.getDescription() != null
                        && l.getDescription().trim().toLowerCase(Locale.ROOT).equals(normDesc)
                        && l.getUnitPrice() != null
                        && l.getUnitPrice().compareTo(unitPrice) == 0);
        if (exists) {
            throw new ConflictException("Ligne identique déjà présente : augmentez la quantité au lieu d'ajouter un doublon");
        }
    }

    private Set<String> parseCurrencies(String raw) {
        Set<String> set = new HashSet<>();
        if (raw != null) {
            for (String s : raw.split(",")) {
                if (!s.isBlank()) set.add(s.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (set.isEmpty()) set.add("TND");
        return set;
    }

    private void applyDiscount(Invoice invoice, BigDecimal discountAmount, BigDecimal discountPercent) {
        if (discountAmount != null && discountPercent != null) {
            throw new BadRequestException("Spécifiez soit discountAmount, soit discountPercent, pas les deux");
        }
        BigDecimal subtotal = invoice.getSubtotal() != null ? invoice.getSubtotal() : BigDecimal.ZERO;
        if (discountPercent != null) {
            if (discountPercent.compareTo(BigDecimal.ZERO) < 0 || discountPercent.compareTo(new BigDecimal("100")) > 0) {
                throw new BadRequestException("Le pourcentage de remise doit être compris entre 0 et 100");
            }
            invoice.setDiscountPercent(discountPercent.signum() > 0 ? discountPercent : null);
            invoice.setDiscountAmount(percentOf(subtotal, discountPercent));
        } else if (discountAmount != null) {
            if (discountAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new BadRequestException("La remise ne peut pas être négative");
            }
            if (discountAmount.compareTo(subtotal) > 0) {
                throw new BadRequestException("La remise ne peut pas dépasser le sous-total (" + subtotal + ")");
            }
            invoice.setDiscountPercent(null);
            invoice.setDiscountAmount(discountAmount.setScale(2, RoundingMode.HALF_UP));
        }
    }

    private void ensureEditable(Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException("Impossible de modifier une facture au statut " + invoice.getStatus());
        }
    }

    private void checkReadAccess(Invoice invoice) {
        if (!identityProvider.isSecurityEnabled()) return;
        String actorId = requireActorId();
        String role = requireActorRole();
        if (ROLE_OWNER.equals(role)) {
            if (!Objects.equals(invoice.getOwnerId(), actorId)) {
                throw new ForbiddenException("Accès refusé : cette facture appartient à un autre propriétaire");
            }
        } else if (ROLE_GUEST.equals(role)) {
            String email = identityProvider.getVerifiedEmail();
            boolean sameEmail = email != null && invoice.getCustomerEmail() != null
                    && email.equalsIgnoreCase(invoice.getCustomerEmail().trim());
            if (!Objects.equals(invoice.getUserId(), actorId) && !sameEmail) {
                throw new ForbiddenException("Accès refusé : cette facture appartient à un autre voyageur");
            }
        } else {
            throw new ForbiddenException("Rôle non autorisé : " + role);
        }
    }

    private void checkWriteRole() {
        if (!identityProvider.isSecurityEnabled()) return;
        requireActorId();
        String role = requireActorRole();
        if (!ROLE_OWNER.equals(role)) {
            throw new ForbiddenException("Accès refusé : seul un propriétaire peut modifier des factures");
        }
    }

    private void checkOwnerAccess(Invoice invoice) {
        if (!identityProvider.isSecurityEnabled()) return;
        String actorId = requireActorId();
        if (!Objects.equals(invoice.getOwnerId(), actorId)) {
            throw new ForbiddenException("Accès refusé : vous n'êtes pas le propriétaire de cette facture");
        }
    }

    private String requireActorId() {
        String id = identityProvider.getCurrentUserId();
        if (id == null || id.isBlank()) throw new ForbiddenException("Utilisateur non identifié");
        return id;
    }

    private String requireActorRole() {
        String role = identityProvider.getCurrentUserRole();
        if (role == null || role.isBlank()) throw new ForbiddenException("Rôle non reconnu");
        return role;
    }

    private Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) return Sort.by(Sort.Direction.DESC, "createdAt");
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        Sort.Direction dir = (parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim()))
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(dir, field);
    }

    private BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (val instanceof BigDecimal bd) return bd.setScale(2, RoundingMode.HALF_UP);
        if (val instanceof Number n) return BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        return new BigDecimal(String.valueOf(val)).setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, Object> createdEvent(Invoice i) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("eventId", "invoice-" + i.getId() + "-created");
        payload.put("invoiceId", i.getId());
        payload.put("invoiceNumber", i.getInvoiceNumber());
        payload.put("reservationId", i.getReservationId());
        payload.put("userId", i.getUserId());
        payload.put("totalAmount", i.getTotalAmount());
        payload.put("currency", i.getCurrency());
        payload.put("status", i.getStatus().name());
        payload.put("linesCount", i.getLines().size());
        return payload;
    }

    /**
     * Prévient reservation-service (invoice.paid confirme la réservation, invoice.failed l'annule) et les notifications.
     * Une facture sans réservation n'est pas publiée : le consommateur de reservation-service exige un reservationId.
     */
    private void publishPayment(String routingKey, Invoice invoice) {
        if (invoice.getReservationId() != null) {
            events.publishSafely(routingKey, paymentEvent(invoice));
        }
    }

    private Map<String, Object> paymentEvent(Invoice i) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("eventId", "invoice-" + i.getId() + "-" + i.getStatus().name().toLowerCase(Locale.ROOT));
        payload.put("ownerId", i.getOwnerId());
        payload.put("amount", i.getTotalAmount());
        payload.put("invoiceId", i.getId());
        payload.put("invoiceNumber", i.getInvoiceNumber());
        payload.put("reservationId", i.getReservationId());
        payload.put("userId", i.getUserId());
        payload.put("paymentRef", i.getPaymentRef());
        payload.put("status", i.getStatus().name());
        return payload;
    }

    private Invoice getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable : " + id));
    }
}
