package com.stayeasy.facturation.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Création d'un code promo : soit un pourcentage, soit un montant fixe. */
public record PromoCodeRequest(
        @NotNull(message = "obligatoire") @Pattern(regexp = "\\s*[A-Za-z0-9]{3,20}\\s*", message = "3 à 20 lettres ou chiffres") String code,
        @DecimalMin(value = "1", message = "entre 1 et 99") @DecimalMax(value = "99", message = "entre 1 et 99") @Digits(integer = 2, fraction = 2, message = "deux décimales au maximum") BigDecimal discountPercent,
        @Positive(message = "doit être supérieur à 0") @Digits(integer = 10, fraction = 2, message = "deux décimales au maximum") BigDecimal discountAmount,
        LocalDate startDate,
        @NotNull(message = "obligatoire") LocalDate endDate,
        @Positive(message = "doit être supérieur à 0") Integer maxUses) {
}
