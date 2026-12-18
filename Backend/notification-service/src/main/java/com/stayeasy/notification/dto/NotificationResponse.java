package com.stayeasy.notification.dto;

import com.stayeasy.notification.entity.NotificationStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class NotificationResponse {
    private Long id;
    private String eventId;
    private String recipientId;
    private String userId;
    private String recipientRole;
    private String recipientEmail;
    private String sourceService;
    private String type;
    private String title;
    private String message;
    private String channel;
    private NotificationStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;
    private LocalDateTime readAt;
    private int retryCount;
    private String lastError;
}
