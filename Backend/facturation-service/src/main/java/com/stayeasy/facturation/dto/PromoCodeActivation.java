package com.stayeasy.facturation.dto;

import jakarta.validation.constraints.NotNull;

public record PromoCodeActivation(@NotNull(message = "obligatoire") Boolean active) {
}
