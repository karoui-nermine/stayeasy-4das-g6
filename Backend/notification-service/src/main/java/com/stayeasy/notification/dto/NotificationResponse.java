package com.stayeasy.notification.dto;

import com.stayeasy.notification.entity.NotificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class NotificationResponse {
    @Schema(example = "42")
    private Long id;
    @Schema(example = "reservation-12-confirmed")
    private String eventId;
    @Schema(example = "1")
    private String recipientId;
    private String userId;
    @Schema(example = "CLIENT")
    private String recipientRole;
    @Schema(example = "voyageur@stayeasy.tn")
    private String recipientEmail;
    @Schema(example = "reservation-service")
    private String sourceService;
    @Schema(example = "RESERVATION")
    private String type;
    @Schema(example = "Réservation confirmée")
    private String title;
    @Schema(example = "Votre réservation #12 est confirmée.")
    private String message;
    @Schema(example = "EMAIL")
    private String channel;
    private NotificationStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;
    private LocalDateTime readAt;
    private int retryCount;
    private String lastError;
}
