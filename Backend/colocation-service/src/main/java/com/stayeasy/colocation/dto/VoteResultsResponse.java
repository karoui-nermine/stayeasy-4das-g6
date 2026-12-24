package com.stayeasy.colocation.dto;

import lombok.Data;
import java.util.Map;

@Data
public class VoteResultsResponse {
    private Long voteId;
    private long totalBallots;
    private Map<String, Long> results;
}
