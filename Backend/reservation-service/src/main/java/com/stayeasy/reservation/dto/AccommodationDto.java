package com.stayeasy.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Vue minimale d'un hebergement renvoye par accommodation-service. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AccommodationDto {
    private Long id;
    private String ownerId;
}
