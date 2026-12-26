package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.StayJoinRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface StayJoinRequestRepository extends JpaRepository<StayJoinRequest, Long> {
    List<StayJoinRequest> findBySharedStayIdAndStatusOrderByRequestedAtAsc(Long stayId, String status);
    Optional<StayJoinRequest> findBySharedStayIdAndUserId(Long stayId, String userId);
    List<StayJoinRequest> findByUserIdAndStatusOrderByRequestedAtDesc(String userId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StayJoinRequest r where r.id = :id")
    Optional<StayJoinRequest> findByIdForUpdate(@Param("id") Long id);
}
