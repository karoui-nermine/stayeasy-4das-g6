package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class JoinRequestResponse {
    private Long id;
    private Long sharedStayId;
    private String userId;
    private String status;
    private LocalDateTime requestedAt;
    private LocalDateTime decidedAt;
    private String firstName;
    private String lastName;
    private String displayName;
}
