package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.ActivityParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ActivityParticipantRepository extends JpaRepository<ActivityParticipant, Long> {
    List<ActivityParticipant> findByActivityIdOrderByRegisteredAtAsc(Long activityId);
    Optional<ActivityParticipant> findByActivityIdAndUserId(Long activityId, String userId);
    void deleteByActivityId(Long activityId);
}
