package com.stayeasy.maintenance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Chambre telle que renvoyée par le microservice Accommodation (GET /api/rooms et /api/rooms/{id}).
 * On ne garde que les champs utiles ; les autres champs du JSON sont ignorés.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RoomDto {
    private Long id;
    private String number;
    private String type;
    private Integer capacity;
    private String status;
    private Long accommodationId;
}
