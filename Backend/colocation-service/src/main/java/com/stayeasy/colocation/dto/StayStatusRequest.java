package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class StayStatusRequest {
    @NotBlank
    @Pattern(regexp = "CLOSED|CANCELLED")
    private String status;
}
