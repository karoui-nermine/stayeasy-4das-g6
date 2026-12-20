package com.stayeasy.colocation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "vote_ballot", uniqueConstraints =
        @UniqueConstraint(name = "uk_vote_ballot_user", columnNames = {"vote_id", "user_id"}))
@Getter @Setter @NoArgsConstructor
public class VoteBallot {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "vote_id", nullable = false)
    private Long voteId;
    @Column(name = "user_id", nullable = false)
    private String userId;
    @Column(name = "option_label", nullable = false)
    private String optionLabel;
    @Column(nullable = false)
    private LocalDateTime castAt = LocalDateTime.now();
}
