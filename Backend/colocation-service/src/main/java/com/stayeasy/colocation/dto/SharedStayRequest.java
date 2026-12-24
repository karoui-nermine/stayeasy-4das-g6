package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@Data
public class SharedStayRequest {
    @NotBlank
    @Size(max = 120)
    private String title;
    @Size(max = 1000)
    private String description;
    @NotNull
    private LocalDate startDate;
    @NotNull
    private LocalDate endDate;
    @NotNull
    @Min(1)
    private Integer maxParticipants;
    @NotBlank
    @Pattern(regexp = "NATURE|BIEN_ETRE|CULTURE|AVENTURE|DETENTE|AUTRE")
    private String experienceType;
    @NotNull
    private Long accommodationId;
}
