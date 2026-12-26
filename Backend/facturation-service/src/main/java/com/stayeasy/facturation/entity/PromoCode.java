package com.stayeasy.facturation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Code promo créé par un propriétaire. Une seule des deux remises est renseignée. */
@Entity
@Table(name = "promo_code")
@Getter
@Setter
@NoArgsConstructor
public class PromoCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Toujours en majuscules : l'unicité ne dépend pas de la casse. */
    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(name = "discount_percent", precision = 5, scale = 2)
    private BigDecimal discountPercent;

    @Column(name = "discount_amount", precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "start_date")
    private LocalDate startDate;

    /** Dernier jour de validité, inclus. */
    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "max_uses")
    private Integer maxUses;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /** Remise en montant pour ce sous-total (avant TVA), jamais supérieure au sous-total. */
    public BigDecimal discountOn(BigDecimal subtotal) {
        BigDecimal discount = discountPercent != null
                ? subtotal.multiply(discountPercent).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP)
                : discountAmount;
        return discount.min(subtotal).setScale(2, RoundingMode.HALF_UP);
    }
}
