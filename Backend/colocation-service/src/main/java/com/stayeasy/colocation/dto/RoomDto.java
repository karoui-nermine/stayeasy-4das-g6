package com.stayeasy.colocation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Chambre lue dans accommodation-service. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RoomDto {
    private Long id;
    private String number;
    private String type;
    private Long accommodationId;
}
