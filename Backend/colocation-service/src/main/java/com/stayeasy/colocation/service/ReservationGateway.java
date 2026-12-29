package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.ReservationClient;
import com.stayeasy.colocation.dto.ReservationCreateDto;
import com.stayeasy.colocation.dto.ReservationDto;
import com.stayeasy.colocation.exception.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/** Appels synchrones (OpenFeign) à reservation-service, avec ses messages d'erreur rendus tels quels. */
@Component
public class ReservationGateway {
    private final ReservationClient client;
    private final ObjectMapper json;

    public ReservationGateway(ReservationClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    public ReservationDto create(ReservationCreateDto request) { return call(() -> client.create(request)); }
    public ReservationDto get(Long id) { return call(() -> client.get(id)); }
    public ReservationDto cancel(Long id) { return call(() -> client.cancel(id)); }

    private ReservationDto call(Supplier<ReservationDto> request) {
        try {
            return request.get();
        } catch (FeignException e) {
            String message = message(e);
            throw switch (e.status()) {
                case 400 -> new BadRequestException(message);
                case 403 -> new ForbiddenException(message);
                case 404 -> new ResourceNotFoundException(message);
                case 409 -> new ConflictException(message);
                default -> unavailable();
            };
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    private String message(FeignException e) {
        try {
            return json.readTree(e.contentUTF8()).path("message").asText("Demande refusée par le service Réservation");
        } catch (Exception ignored) {
            return "Demande refusée par le service Réservation";
        }
    }

    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Service Réservation indisponible : réessayez dans un instant");
    }
}
