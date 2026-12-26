package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ActivityParticipantResponse {
    private Long id;
    private Long activityId;
    private String userId;
    private LocalDateTime registeredAt;
}
