package com.stayeasy.colocation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class VoteBallotRequest {
    @NotBlank
    @Size(max = 120)
    private String option;
}
