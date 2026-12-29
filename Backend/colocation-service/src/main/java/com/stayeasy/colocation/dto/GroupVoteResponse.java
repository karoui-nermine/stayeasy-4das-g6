package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class GroupVoteResponse {
    private Long id;
    private Long sharedStayId;
    private String title;
    private LocalDateTime deadline;
    private String status;
    private List<String> options;
    /** Option choisie par la personne connectée, ou null si elle n'a pas encore voté. */
    private String myChoice;
}
