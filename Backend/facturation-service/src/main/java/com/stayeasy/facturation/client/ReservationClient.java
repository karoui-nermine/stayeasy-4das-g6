package com.stayeasy.facturation.client;

import com.stayeasy.facturation.dto.ReservationDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// Client OpenFeign résolu via Eureka vers reservation-service
@FeignClient(name = "${app.reservation.service-name:reservation}", configuration = ReservationClientConfiguration.class)
public interface ReservationClient {

    @GetMapping("/api/reservations/{id}")
    ReservationDto getReservation(@PathVariable("id") Long id);
}
