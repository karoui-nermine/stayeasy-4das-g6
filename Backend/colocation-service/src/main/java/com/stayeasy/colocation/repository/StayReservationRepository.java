package com.stayeasy.colocation.repository;

import com.stayeasy.colocation.entity.StayReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StayReservationRepository extends JpaRepository<StayReservation, Long> {
    List<StayReservation> findBySharedStayIdOrderByIdDesc(Long sharedStayId);

    /** Verrouille la ligne : une action de l'organisateur et un message RabbitMQ passent l'un après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StayReservation r where r.reservationId = :reservationId")
    Optional<StayReservation> lockByReservationId(@Param("reservationId") Long reservationId);
}
