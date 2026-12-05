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

    @Column(name = "invoice_number", unique = true, nullable = false)
    private String invoiceNumber;

    @Column(name = "reservation_id", unique = true)
    private Long reservationId;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "owner_id")
    private String ownerId;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Column(nullable = false)
    private String currency = "TND";

    @Column(name = "payment_url")
    private String paymentUrl;

    @Column(name = "payment_ref")
    private String paymentRef;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status = InvoiceStatus.ISSUED;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    // Relation 1:N avec cascade et suppression des lignes orphelines
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id ASC")
    private List<InvoiceLine> lines = new ArrayList<>();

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
        recalculateTotal();
    }

    @PreUpdate
    protected void onUpdate() {
        recalculateTotal();
    }

    /** Ajoute une ligne à la facture et recalcule le total. */
    public void addLine(InvoiceLine line) {
        line.setInvoice(this);
        line.computeLineTotal();
        this.lines.add(line);
        recalculateTotal();
    }

    /** Supprime une ligne de la facture et recalcule le total. */
    public void removeLine(InvoiceLine line) {
        this.lines.remove(line);
        line.setInvoice(null);
        recalculateTotal();
    }

    /** Vide toutes les lignes de la facture et remet le total à zéro. */
    public void clearLines() {
        for (InvoiceLine line : this.lines) {
            line.setInvoice(null);
        }
        this.lines.clear();
        recalculateTotal();
    }

    /** Recalcule totalAmount comme la somme exacte des lineTotal. */
    public void recalculateTotal() {
        BigDecimal sum = BigDecimal.ZERO;
        for (InvoiceLine line : this.lines) {
            line.computeLineTotal();
            if (line.getLineTotal() != null) {
                sum = sum.add(line.getLineTotal());
            }
        }
        this.totalAmount = sum.setScale(2, RoundingMode.HALF_UP);
    }
}
