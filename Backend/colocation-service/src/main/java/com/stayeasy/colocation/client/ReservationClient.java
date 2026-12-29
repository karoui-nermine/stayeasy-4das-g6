package com.stayeasy.colocation.client;

import com.stayeasy.colocation.dto.ReservationCreateDto;
import com.stayeasy.colocation.dto.ReservationDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** Réservations du groupe, au nom de l'organisateur connecté. */
@FeignClient(name = "reservation", configuration = ReservationClientConfiguration.class)
public interface ReservationClient {
    @PostMapping("/api/reservations")
    ReservationDto create(@RequestBody ReservationCreateDto request);

    @GetMapping("/api/reservations/{id}")
    ReservationDto get(@PathVariable("id") Long id);

    @PatchMapping("/api/reservations/{id}/cancel")
    ReservationDto cancel(@PathVariable("id") Long id);
}
