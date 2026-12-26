package com.stayeasy.facturation.service;

import com.stayeasy.facturation.dto.PromoCodeRequest;
import com.stayeasy.facturation.dto.PromoCodeResponse;
import com.stayeasy.facturation.dto.PromoCodeResponse.State;
import com.stayeasy.facturation.entity.Invoice;
import com.stayeasy.facturation.entity.PromoCode;
import com.stayeasy.facturation.exception.BadRequestException;
import com.stayeasy.facturation.exception.ConflictException;
import com.stayeasy.facturation.exception.ForbiddenException;
import com.stayeasy.facturation.exception.ResourceNotFoundException;
import com.stayeasy.facturation.repository.InvoiceRepository;
import com.stayeasy.facturation.repository.PromoCodeRepository;
import com.stayeasy.facturation.security.IdentityProvider;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Codes promo : gestion par le propriétaire et contrôle des règles d'utilisation. */
@Service
public class PromoCodeService {

    private final PromoCodeRepository repository;
    private final InvoiceRepository invoices;
    private final IdentityProvider identityProvider;

    public PromoCodeService(PromoCodeRepository repository, InvoiceRepository invoices, IdentityProvider identityProvider) {
        this.repository = repository;
        this.invoices = invoices;
        this.identityProvider = identityProvider;
    }

    @Transactional(readOnly = true)
    public List<PromoCodeResponse> findAll() {
        checkManager();
        Map<String, Long> uses = new HashMap<>();
        for (Object[] row : repository.countUses()) uses.put((String) row[0], (Long) row[1]);
        return repository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .map(p -> toResponse(p, uses.getOrDefault(p.getCode(), 0L))).toList();
    }

    @Transactional
    public PromoCodeResponse create(PromoCodeRequest req) {
        checkManager();
        if ((req.discountPercent() == null) == (req.discountAmount() == null)) {
            throw new BadRequestException("Indique soit un pourcentage, soit un montant");
        }
        if (req.endDate().isBefore(LocalDate.now())) {
            throw new BadRequestException("La date de fin est déjà passée");
        }
        if (req.startDate() != null && req.startDate().isAfter(req.endDate())) {
            throw new BadRequestException("La date de début doit précéder la date de fin");
        }
        String code = normalize(req.code());
        if (repository.existsByCode(code)) {
            throw new ConflictException("Le code " + code + " existe déjà");
        }
        PromoCode promo = new PromoCode();
        promo.setCode(code);
        promo.setDiscountPercent(req.discountPercent());
        promo.setDiscountAmount(req.discountAmount());
        promo.setStartDate(req.startDate());
        promo.setEndDate(req.endDate());
        promo.setMaxUses(req.maxUses());
        promo.setCreatedBy(identityProvider.getCurrentUserId());
        return toResponse(repository.save(promo), 0);
    }

    @Transactional
    public PromoCodeResponse setActive(String code, boolean active) {
        checkManager();
        PromoCode promo = repository.findByCodeForUpdate(normalize(code))
                .orElseThrow(() -> new ResourceNotFoundException("Code promo introuvable : " + code));
        promo.setActive(active);
        return toResponse(repository.save(promo), repository.findInvoiceIdsUsing(promo.getCode()).size());
    }

    /** Verrouille le code et vérifie toutes ses règles pour cette facture. */
    PromoCode reserve(String input, Invoice invoice) {
        boolean guest = identityProvider.isSecurityEnabled();
        PromoCode promo = repository.findByCodeForUpdate(normalize(input)).orElse(null);
        if (promo == null) throw refusal(guest, "Ce code promo n'existe pas");
        List<Long> users = repository.findInvoiceIdsUsing(promo.getCode());
        switch (state(promo, users.size())) {
            case DISABLED -> throw refusal(guest, "Ce code promo est désactivé");
            case NOT_STARTED -> throw refusal(guest, "Ce code promo n'est pas encore valable");
            case EXPIRED -> throw new ConflictException("Ce code promo a expiré");
            case EXHAUSTED -> throw new ConflictException("Ce code promo a atteint son nombre maximum d'utilisations");
            case ACTIVE -> { }
        }
        if (!users.isEmpty()) {
            var sameVisitor = InvoiceDashboardService.invoicesOfSameVisitor(invoices.findAllFacts(), invoice.getId());
            if (users.stream().anyMatch(sameVisitor::contains)) {
                throw new ConflictException(guest ? "Tu as déjà utilisé ce code promo" : "Ce visiteur a déjà utilisé ce code promo");
            }
        }
        return promo;
    }

    PromoCode get(String code) {
        return repository.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Code promo introuvable : " + code));
    }

    /** Un visiteur n'apprend pas si un code existe quand il n'est pas utilisable. */
    private static ConflictException refusal(boolean guest, String reason) {
        return new ConflictException(guest ? "Ce code promo n'est pas valable" : reason);
    }

    private static State state(PromoCode p, long uses) {
        LocalDate today = LocalDate.now();
        if (!p.isActive()) return State.DISABLED;
        if (p.getEndDate().isBefore(today)) return State.EXPIRED;
        if (p.getStartDate() != null && p.getStartDate().isAfter(today)) return State.NOT_STARTED;
        return p.getMaxUses() != null && uses >= p.getMaxUses() ? State.EXHAUSTED : State.ACTIVE;
    }

    private static PromoCodeResponse toResponse(PromoCode p, long uses) {
        return new PromoCodeResponse(p.getCode(), p.getDiscountPercent(), p.getDiscountAmount(), p.getStartDate(),
                p.getEndDate(), p.getMaxUses(), uses, p.isActive(), state(p, uses));
    }

    private static String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private void checkManager() {
        if (identityProvider.isSecurityEnabled()) {
            throw new ForbiddenException("Les codes promo sont réservés au propriétaire");
        }
    }
}
