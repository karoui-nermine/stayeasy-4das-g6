package com.stayeasy.accommodation.dto;

import lombok.Data;
import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Data
public class AccommodationRequest {
    @NotBlank(message = "Le nom est obligatoire")
    private String name;
    private String description;
    @NotBlank(message = "L'adresse est obligatoire")
    private String address;
    @NotBlank(message = "La ville est obligatoire")
    private String city;
    @NotBlank(message = "Le type est obligatoire")
    private String type;
    @NotNull(message = "La capacite maximale est obligatoire")
    @Positive(message = "La capacite maximale doit etre positive")
    private Integer maxCapacity;
    @NotNull(message = "Le prix par nuit est obligatoire")
    @DecimalMin(value = "0.0", inclusive = false, message = "Le prix par nuit doit etre positif")
    private BigDecimal pricePerNight;
    @NotBlank(message = "Le proprietaire est obligatoire")
    private String ownerId;
    private String status;
}
