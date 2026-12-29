package com.stayeasy.facturation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "invoice")
@Getter
@Setter
@NoArgsConstructor
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(name = "invoice_number", unique = true, nullable = false)
    private String invoiceNumber;

    @Column(name = "idempotency_key", unique = true)
    private String idempotencyKey;

    @Column(name = "reservation_id", unique = true)
    private Long reservationId;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "owner_id")
    private String ownerId;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_email")
    private String customerEmail;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /** Pourcentage saisi pour la remise, sinon null (montant fixe ou code promo) : la remise suit alors le sous-total. */
    @Column(name = "discount_percent", precision = 5, scale = 2)
    private BigDecimal discountPercent;

    /** Code promo à l'origine de la remise, sinon null. */
    @Column(name = "promo_code", length = 20)
    private String promoCode;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false)
    private String currency = "TND";

    @Column(name = "payment_url")
    private String paymentUrl;

    @Column(name = "payment_ref")
    private String paymentRef;

    @Column(name = "payment_provider")
    private String paymentProvider;

    @Column(name = "gateway_payment_ref", unique = true)
    private String gatewayPaymentRef;

    /** Dernier statut lu chez Mollie (open, paid, failed, canceled, expired) : non enregistré en base. */
    @jakarta.persistence.Transient
    private String gatewayPaymentStatus;

    @Column(name = "payment_link")
    private String paymentLink;

    @Column(name = "payment_attempted_at")
    private LocalDateTime paymentAttemptedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status = InvoiceStatus.ISSUED;

    @Column(name = "due_date")
    private LocalDateTime dueDate;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "refund_required", nullable = false)
    private boolean refundRequired = false;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "cancellation_mail_sent_at")
    private LocalDateTime cancellationMailSentAt;

    @Column(name = "cancellation_mail_attempts", nullable = false)
    private int cancellationMailAttempts = 0;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    // Relation 1:N avec cascade et suppression des lignes orphelines
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id ASC")
    private List<InvoiceLine> lines = new ArrayList<>();

    /** Publié par Spring Data à chaque enregistrement : GroupBillingService met alors à jour les parts du groupe. */
    public record Saved(Long reservationId) {
    }

    @org.springframework.data.domain.DomainEvents
    java.util.Collection<Object> domainEvents() {
        return List.of(new Saved(reservationId));
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (status == null) {
            status = InvoiceStatus.ISSUED;
        }
        if (currency == null || currency.isBlank()) {
            currency = "TND";
        }
        if (subtotal == null) {
            subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (discountAmount == null) {
            discountAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (taxAmount == null) {
            taxAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (totalAmount == null) {
            totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
    }

    /** Ajoute une ligne à la facture et recalcule les montants. */
    public void addLine(InvoiceLine line, BigDecimal taxRate) {
        line.setInvoice(this);
        line.computeLineTotal();
        this.lines.add(line);
        recalculateAmounts(taxRate);
    }

    /** Ajoute une ligne avec taux de taxe nul (compatibilité). */
    public void addLine(InvoiceLine line) {
        addLine(line, BigDecimal.ZERO);
    }

    /** Supprime une ligne de la facture et recalcule les montants. */
    public void removeLine(InvoiceLine line, BigDecimal taxRate) {
        this.lines.remove(line);
        line.setInvoice(null);
        recalculateAmounts(taxRate);
    }

    /** Vide toutes les lignes de la facture et remet les montants à zéro. */
    public void clearLines(BigDecimal taxRate) {
        for (InvoiceLine line : this.lines) {
            line.setInvoice(null);
        }
        this.lines.clear();
        recalculateAmounts(taxRate);
    }

    /** Recalcule subtotal (ITEM + FEE), discountAmount, ligne TAX, taxAmount et totalAmount sans double comptage. */
    public void recalculateAmounts(BigDecimal taxRate, BigDecimal serviceFeeRate, BigDecimal serviceFeeFixed) {
        this.lines.removeIf(l -> l.getLineType() == LineType.FEE || l.getLineType() == LineType.TAX);

        BigDecimal itemsSum = BigDecimal.ZERO;
        for (InvoiceLine line : this.lines) {
            if (line.getLineType() == null) {
                line.setLineType(LineType.ITEM);
            }
            line.computeLineTotal();
            if (line.getLineTotal() != null) {
                itemsSum = itemsSum.add(line.getLineTotal());
            }
        }
        itemsSum = itemsSum.setScale(2, RoundingMode.HALF_UP);

        BigDecimal feeAmount = BigDecimal.ZERO;
        if (itemsSum.compareTo(BigDecimal.ZERO) > 0) {
            if (serviceFeeRate != null && serviceFeeRate.compareTo(BigDecimal.ZERO) > 0) {
                feeAmount = feeAmount.add(itemsSum.multiply(serviceFeeRate));
            }
            if (serviceFeeFixed != null && serviceFeeFixed.compareTo(BigDecimal.ZERO) > 0) {
                feeAmount = feeAmount.add(serviceFeeFixed);
            }
        }
        feeAmount = feeAmount.setScale(2, RoundingMode.HALF_UP);
        if (feeAmount.compareTo(BigDecimal.ZERO) > 0) {
            InvoiceLine feeLine = new InvoiceLine();
            feeLine.setInvoice(this);
            feeLine.setLineType(LineType.FEE);
            feeLine.setDescription("Frais de service");
            feeLine.setQuantity(1);
            feeLine.setUnitPrice(feeAmount);
            feeLine.computeLineTotal();
            this.lines.add(feeLine);
        }

        this.subtotal = itemsSum.add(feeAmount).setScale(2, RoundingMode.HALF_UP);

        BigDecimal discount = this.discountAmount != null
                ? this.discountAmount.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (discount.compareTo(BigDecimal.ZERO) < 0) {
            discount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (discount.compareTo(this.subtotal) > 0) {
            discount = this.subtotal;
        }
        this.discountAmount = discount;

        BigDecimal rate = taxRate != null ? taxRate : BigDecimal.ZERO;
        BigDecimal taxableBase = this.subtotal.subtract(this.discountAmount);
        BigDecimal computedTax = taxableBase.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        if (computedTax.compareTo(BigDecimal.ZERO) > 0) {
            InvoiceLine taxLine = new InvoiceLine();
            taxLine.setInvoice(this);
            taxLine.setLineType(LineType.TAX);
            taxLine.setDescription("TVA (" + rate.multiply(new BigDecimal("100")).stripTrailingZeros().toPlainString() + "%)");
            taxLine.setQuantity(1);
            taxLine.setUnitPrice(computedTax);
            taxLine.computeLineTotal();
            this.lines.add(taxLine);
        }

        this.taxAmount = computedTax;
        this.totalAmount = taxableBase.add(this.taxAmount).setScale(2, RoundingMode.HALF_UP);
    }

    /** Compatibilité : recalcule avec frais de service à zéro. */
    public void recalculateAmounts(BigDecimal taxRate) {
        recalculateAmounts(taxRate, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
