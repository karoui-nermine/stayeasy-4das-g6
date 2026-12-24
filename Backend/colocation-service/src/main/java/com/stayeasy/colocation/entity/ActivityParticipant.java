package com.stayeasy.colocation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "activity_participant", uniqueConstraints =
        @UniqueConstraint(name = "uk_activity_participant_user", columnNames = {"activity_id", "user_id"}))
@Getter @Setter @NoArgsConstructor
public class ActivityParticipant {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "activity_id", nullable = false)
    private Long activityId;
    @Column(name = "user_id", nullable = false)
    private String userId;
    @Column(nullable = false)
    private LocalDateTime registeredAt = LocalDateTime.now();
}
