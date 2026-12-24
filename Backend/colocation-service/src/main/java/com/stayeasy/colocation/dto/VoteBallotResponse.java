package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class VoteBallotResponse {
    private Long voteId;
    private String option;
    private LocalDateTime castAt;
}
