package com.stayeasy.colocation.controller;

import com.stayeasy.colocation.dto.StayReservationRequest;
import com.stayeasy.colocation.dto.StayReservationResponse;
import com.stayeasy.colocation.service.StayReservationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shared-stays/{stayId}/reservations")
@Tag(name = "Réservations de groupe")
public class StayReservationController {
    private final StayReservationService service;

    public StayReservationController(StayReservationService service) {
        this.service = service;
    }

    @GetMapping
    public List<StayReservationResponse> all(@PathVariable Long stayId) {
        return service.findAll(stayId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StayReservationResponse create(@PathVariable Long stayId, @Valid @RequestBody StayReservationRequest request) {
        return service.create(stayId, request.getRoomId());
    }

    @PatchMapping("/{reservationId}/cancel")
    public StayReservationResponse cancel(@PathVariable Long stayId, @PathVariable Long reservationId) {
        return service.cancel(stayId, reservationId);
    }
}
