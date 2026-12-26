package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

@Data
public class MatchRequest {
    @NotNull
    private Long sharedStayId;
    @Size(max = 10)
    private List<@Pattern(regexp = "NATURE|BIEN_ETRE|CULTURE|AVENTURE|DETENTE|AUTRE") String> preferences;
    @PositiveOrZero
    private Double budgetMax;
}
