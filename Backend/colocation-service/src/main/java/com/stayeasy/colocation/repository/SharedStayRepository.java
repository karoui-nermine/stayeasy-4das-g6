package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.SharedStay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;

public interface SharedStayRepository extends JpaRepository<SharedStay, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SharedStay s where s.id = :id")
    Optional<SharedStay> findByIdForUpdate(@Param("id") Long id);

    Page<SharedStay> findByCreatorIdOrderByStartDateDesc(String creatorId, Pageable pageable);

    @Query("select s from SharedStay s where s.status = 'OPEN' and s.startDate >= :today and s.creatorId <> :excludedCreatorId " +
            "and (:experienceType is null or upper(s.experienceType) = upper(:experienceType)) " +
            "and (:dateFrom is null or s.endDate >= :dateFrom) " +
            "and (:dateTo is null or s.startDate <= :dateTo)")
    Page<SharedStay> searchOpen(@Param("experienceType") String experienceType,
                                @Param("dateFrom") LocalDate dateFrom,
                                @Param("dateTo") LocalDate dateTo,
                                @Param("today") LocalDate today,
                                @Param("excludedCreatorId") String excludedCreatorId,
                                Pageable pageable);
}
