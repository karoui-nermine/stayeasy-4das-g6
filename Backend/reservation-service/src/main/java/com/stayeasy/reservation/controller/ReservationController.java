package com.stayeasy.reservation.controller;

import com.stayeasy.reservation.dto.ReservationAvailability;
import com.stayeasy.reservation.dto.ReservationRejectRequest;
import com.stayeasy.reservation.dto.ReservationRequest;
import com.stayeasy.reservation.dto.ReservationResponse;
import com.stayeasy.reservation.dto.ReservationUpdateRequest;
import com.stayeasy.reservation.service.ReservationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "Reservations")
public class ReservationController {
    @Value("${server.port}")
    private String port;

    @GetMapping("/port")
    public String port() {
        return "Instance sur le port " + port;
    }

    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @GetMapping
    public List<ReservationResponse> all() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public ReservationResponse one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/user/{userId}")
    public List<ReservationResponse> byUser(@PathVariable String userId) {
        return service.findByUser(userId);
    }

    @GetMapping("/upcoming")
    public boolean hasUpcomingReservations(@RequestParam List<Long> roomIds) {
        return service.hasUpcomingReservations(roomIds);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse create(@Valid @RequestBody ReservationRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public ReservationResponse update(@PathVariable Long id,
                                      @Valid @RequestBody ReservationUpdateRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/confirm")
    public ReservationResponse confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    /** Le propriétaire vérifie les dates et la chambre avant de répondre à la demande. */
    @GetMapping("/{id}/availability")
    public ReservationAvailability availability(@PathVariable Long id) {
        return service.availability(id);
    }

    /** Refus du propriétaire, avec une raison ; différent de l'annulation faite par le voyageur. */
    @PatchMapping("/{id}/reject")
    public ReservationResponse reject(@PathVariable Long id, @Valid @RequestBody ReservationRejectRequest request) {
        return service.reject(id, request.getReason());
    }

    @PatchMapping("/{id}/cancel")
    public ReservationResponse cancel(@PathVariable Long id) {
        return service.cancel(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}