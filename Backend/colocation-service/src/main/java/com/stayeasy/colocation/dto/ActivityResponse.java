package com.stayeasy.colocation.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ActivityResponse {
    private Long id;
    private Long sharedStayId;
    private String title;
    private LocalDateTime activityDate;
    private String location;
    private java.util.List<ActivityParticipantResponse> participants = java.util.List.of();
}
