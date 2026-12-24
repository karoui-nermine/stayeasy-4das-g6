package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.GroupVote;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupVoteRepository extends JpaRepository<GroupVote, Long> {
    java.util.List<GroupVote> findBySharedStayIdOrderByDeadlineAsc(Long sharedStayId);
}
