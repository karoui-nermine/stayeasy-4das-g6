package com.stayeasy.maintenance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Hébergement renvoyé par Accommodation : son nom pour le choisir, son propriétaire pour le prévenir. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AccommodationDto {
    private Long id;
    private String name;
    private String city;
    private String ownerId;
}
