package com.stayeasy.reservationstub.controller;

import com.stayeasy.reservationstub.dto.ReservationDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "Reservation Stub", description = "Réservations fictives exposées sous le nom Eureka reservation-service")
public class ReservationStubController {

    private final Map<Long, ReservationDto> store = new ConcurrentHashMap<>();

    public ReservationStubController() {
        seed(1L, 101L, "Studio S+1 Tunis Centre", "voyageur-1", "Lina Kazdaghli", "proprio-1",
                LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 18), 3L,
                new BigDecimal("120.00"), new BigDecimal("385.00"), "CONFIRMED");
        seed(2L, 102L, "Chambre Colocation Lac 2", "voyageur-2", "Yassine Gharbi", "proprio-1",
                LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 25), 5L,
                new BigDecimal("85.00"), new BigDecimal("450.00"), "CONFIRMED");
        seed(3L, 103L, "Suite Repos Hammamet", "voyageur-3", "Amira Trabelsi", "proprio-2",
                LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 7), 2L,
                new BigDecimal("180.00"), new BigDecimal("390.00"), "PENDING");
        seed(4L, 104L, "Appartement S+2 Sousse", "voyageur-1", "Lina Kazdaghli", "proprio-2",
                LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 8), 7L,
                new BigDecimal("110.00"), new BigDecimal("800.00"), "CONFIRMED");
        seed(5L, 105L, "Villa Calme Djerba", "voyageur-4", "Mehdi Ben Salah", "proprio-3",
                LocalDate.of(2027, 3, 10), LocalDate.of(2027, 3, 14), 4L,
                new BigDecimal("250.00"), new BigDecimal("1050.00"), "CONFIRMED");
    }

    private void seed(Long id, Long roomId, String roomLabel, String userId, String guestName, String ownerId,
                      LocalDate checkIn, LocalDate checkOut, Long nights,
                      BigDecimal nightlyPrice, BigDecimal totalAmount, String status) {
        store.put(id, new ReservationDto(
                id, roomId, roomLabel, userId, userId, guestName, ownerId,
                checkIn, checkOut, nights, nightlyPrice, totalAmount, "TND",
                status, LocalDateTime.now().plusDays(2)
        ));
    }

    @GetMapping
    @Operation(summary = "Lister toutes les réservations fictives du stub")
    public Collection<ReservationDto> all() {
        return store.values();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Récupérer une réservation fictive par ID (404 si absente)")
    public ReservationDto one(@PathVariable Long id) {
        ReservationDto dto = store.get(id);
        if (dto == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Réservation fictive introuvable : " + id);
        }
        return dto;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajouter une réservation fictive dans le stub en mémoire")
    public ReservationDto create(@RequestBody ReservationDto dto) {
        if (dto.getId() == null) {
            long nextId = store.keySet().stream().mapToLong(Long::longValue).max().orElse(0L) + 1L;
            dto.setId(nextId);
        }
        if (dto.getUserId() == null && dto.getGuestId() != null) {
            dto.setUserId(dto.getGuestId());
        } else if (dto.getGuestId() == null && dto.getUserId() != null) {
            dto.setGuestId(dto.getUserId());
        }
        if (dto.getCurrency() == null) {
            dto.setCurrency("TND");
        }
        store.put(dto.getId(), dto);
        return dto;
    }
}
