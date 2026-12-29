package com.stayeasy.maintenance.client;

import com.stayeasy.maintenance.dto.AccommodationDto;
import com.stayeasy.maintenance.dto.RoomDto;
import com.stayeasy.maintenance.dto.RoomStatusRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Client OpenFeign vers le microservice Accommodation (SCÉNARIO 1 - synchrone).
 *
 * name = "accommodation" : c'est le NOM sous lequel Accommodation est enregistré dans Eureka.
 * Feign demande à Eureka l'adresse réelle (IP + port) : aucune URL n'est écrite en dur.
 * On écrit seulement une interface : Spring génère le code qui fait l'appel HTTP.
 */
@FeignClient(name = "accommodation", configuration = AccommodationClientConfiguration.class)
public interface AccommodationClient {

    /** Tous les hébergements, pour choisir où se trouve le problème. */
    @GetMapping("/api/accommodations")
    List<AccommodationDto> getAccommodations();

    /** Les chambres d'un hébergement (toutes les chambres si accommodationId est null). */
    @GetMapping("/api/rooms")
    List<RoomDto> getRooms(@RequestParam(value = "accommodationId", required = false) Long accommodationId);

    /** Récupère une chambre. Accommodation répond 404 si elle n'existe pas. */
    @GetMapping("/api/rooms/{id}")
    RoomDto getRoom(@PathVariable("id") Long id);

    /** Récupère l'hébergement d'une chambre, pour connaître son propriétaire. */
    @GetMapping("/api/accommodations/{id}")
    AccommodationDto getAccommodation(@PathVariable("id") Long id);

    /** Change le statut d'une chambre (EN_MAINTENANCE, DISPONIBLE...). */
    @PutMapping("/api/rooms/{id}/status")
    RoomDto updateRoomStatus(@PathVariable("id") Long id, @RequestBody RoomStatusRequest body);
}
