package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class JoinDecisionRequest {
    @NotBlank
    @Pattern(regexp = "APPROVE|REJECT")
    private String decision;
}
