package com.stayeasy.colocation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "stay_join_request", uniqueConstraints =
        @UniqueConstraint(name = "uk_stay_join_request_user", columnNames = {"shared_stay_id", "user_id"}))
@Getter @Setter @NoArgsConstructor
public class StayJoinRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "shared_stay_id", nullable = false)
    private Long sharedStayId;
    @Column(name = "user_id", nullable = false)
    private String userId;
    @Column(nullable = false)
    private String status = "PENDING";
    @Column(nullable = false)
    private LocalDateTime requestedAt = LocalDateTime.now();
    private LocalDateTime decidedAt;
}
