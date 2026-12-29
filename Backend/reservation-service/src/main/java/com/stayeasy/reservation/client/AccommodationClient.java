package com.stayeasy.reservation.client;

import com.stayeasy.reservation.dto.AccommodationDto;
import com.stayeasy.reservation.dto.RoomDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "accommodation")
public interface AccommodationClient {



    @GetMapping("/api/rooms/{id}")
    RoomDto getRoom(@PathVariable("id") Long id);

    @GetMapping("/api/accommodations/{id}")
    AccommodationDto getAccommodation(@PathVariable("id") Long id);

    @GetMapping("/api/rooms")
    List<RoomDto> getRooms();

    @GetMapping("/api/accommodations")
    List<AccommodationDto> getAccommodations();
}
