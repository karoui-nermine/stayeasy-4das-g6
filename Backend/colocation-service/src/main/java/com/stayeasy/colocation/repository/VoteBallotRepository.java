package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.VoteBallot;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface VoteBallotRepository extends JpaRepository<VoteBallot, Long> {
    List<VoteBallot> findByVoteId(Long voteId);
    Optional<VoteBallot> findByVoteIdAndUserId(Long voteId, String userId);
}
