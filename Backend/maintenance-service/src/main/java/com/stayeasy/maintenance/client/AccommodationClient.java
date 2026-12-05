package com.stayeasy.maintenance.client;

import com.stayeasy.maintenance.dto.RoomDto;
import com.stayeasy.maintenance.dto.RoomStatusRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Client OpenFeign vers le microservice Accommodation (SCÉNARIO 1 - synchrone).
 *
 * name = "accommodation" : c'est le NOM sous lequel Accommodation est enregistré dans Eureka.
 * Feign demande à Eureka l'adresse réelle (IP + port) : aucune URL n'est écrite en dur.
 * On écrit seulement une interface : Spring génère le code qui fait l'appel HTTP.
 */
@FeignClient(name = "accommodation")
public interface AccommodationClient {

    /** Récupère une chambre. Accommodation répond 404 si elle n'existe pas. */
    @GetMapping("/api/rooms/{id}")
    RoomDto getRoom(@PathVariable("id") Long id);

    /** Change le statut d'une chambre (EN_MAINTENANCE, DISPONIBLE...). */
    @PutMapping("/api/rooms/{id}/status")
    RoomDto updateRoomStatus(@PathVariable("id") Long id, @RequestBody RoomStatusRequest body);
}
