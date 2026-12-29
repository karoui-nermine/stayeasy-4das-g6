package com.stayeasy.reservation.repository;

import com.stayeasy.reservation.entity.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    List<Reservation> findByGuestId(String guestId);

    /** Réservations des logements d'un propriétaire, et celles qu'il a faites lui-même. */
    List<Reservation> findByOwnerIdOrGuestId(String ownerId, String guestId);

    @Query("select count(r)>0 from Reservation r where r.roomId=:roomId and r.status in ('PENDING','CONFIRMED') and r.checkIn<:cout and r.checkOut>:cin")
    boolean overlaps(@Param("roomId") Long roomId, @Param("cin") LocalDate cin, @Param("cout") LocalDate cout);

    // Même chose, en ignorant la réservation qu'on est en train de modifier
    @Query("select count(r)>0 from Reservation r where r.roomId=:roomId and r.id<>:excludeId and r.status in ('PENDING','CONFIRMED') and r.checkIn<:cout and r.checkOut>:cin")
    boolean overlapsExcluding(@Param("roomId") Long roomId, @Param("cin") LocalDate cin,
                              @Param("cout") LocalDate cout, @Param("excludeId") Long excludeId);

    @Query("select count(r)>0 from Reservation r where r.roomId in :roomIds "
            + "and r.status in ('PENDING','CONFIRMED') and r.checkOut>=:today")
    boolean hasUpcomingReservations(@Param("roomIds") List<Long> roomIds,
                                    @Param("today") LocalDate today);
}