package com.stayeasy.facturation.dto;

import jakarta.validation.constraints.NotBlank;

/** Code saisi sur une facture. */
public record PromoCodeInput(@NotBlank(message = "saisis un code") String code) {
}
