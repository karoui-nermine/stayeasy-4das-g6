package com.stayeasy.accommodation.repository;

import com.stayeasy.accommodation.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface RoomRepository extends JpaRepository<Room, Long> {

    @Query("select r from Room r where r.accommodation.id = :accommodationId")
    List<Room> findByAccommodationId(Long accommodationId);

    @Modifying
    @Query("delete from Room r where r.accommodation.id = :accommodationId")
    void deleteByAccommodationId(@Param("accommodationId") Long accommodationId);
}
