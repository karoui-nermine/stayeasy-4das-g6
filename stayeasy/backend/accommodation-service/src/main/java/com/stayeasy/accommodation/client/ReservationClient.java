package com.stayeasy.accommodation.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "reservation")
public interface ReservationClient {

    @GetMapping("/api/reservations/upcoming")
    boolean hasUpcomingReservations(@RequestParam("roomIds") List<Long> roomIds);
}
