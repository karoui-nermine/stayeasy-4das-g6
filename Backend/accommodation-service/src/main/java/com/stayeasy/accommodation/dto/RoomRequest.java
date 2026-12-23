package com.stayeasy.accommodation.dto;

import lombok.Data;
import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Data
public class RoomRequest {
    @NotBlank(message = "Le numero est obligatoire")
    private String number;
    @NotBlank(message = "Le type est obligatoire")
    private String type;
    @NotNull(message = "La capacite est obligatoire")
    @Positive(message = "La capacite doit etre positive")
    private Integer capacity;
    @NotNull(message = "Le prix est obligatoire")
    @DecimalMin(value = "0.0", inclusive = false, message = "Le prix doit etre positif")
    private BigDecimal price;
    private String status;
    @NotNull(message = "L'hébergement est obligatoire")
    private Long accommodationId;
}
