package com.stayeasy.notification.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "notifications",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notification_dedup",
                columnNames = {"event_id", "recipient_id", "channel"}
        )
)
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", length = 100)
    private String eventId;

    @Column(name = "recipient_id", nullable = false, length = 100)
    private String recipientId;

    /** Rôle du destinataire pour cet événement : CLIENT, PROPRIETAIRE ou TECHNICIEN. */
    @Column(name = "recipient_role", length = 30)
    private String recipientRole;

    @Column(name = "recipient_email", length = 180)
    private String recipientEmail;

    @Column(name = "source_service", length = 60)
    private String sourceService;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(nullable = false, length = 30)
    private String channel = "EMAIL";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status = NotificationStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "last_error", length = 500)
    private String lastError;

    public void markAsSent() {
        this.status = NotificationStatus.SENT;
        this.sentAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void markAsFailed(String error) {
        this.status = NotificationStatus.FAILED;
        this.retryCount++;
        this.lastError = error != null && error.length() > 500 ? error.substring(0, 500) : error;
    }

    public void markAsRead() {
        this.readAt = LocalDateTime.now();
    }
}
