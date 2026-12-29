package com.stayeasy.facturation.client;

import com.stayeasy.facturation.dto.ReservationDto;
import com.stayeasy.facturation.exception.ForbiddenException;
import com.stayeasy.facturation.exception.ResourceNotFoundException;
import com.stayeasy.facturation.exception.ServiceUnavailableException;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Service;

/** Adaptateur résilient (Retry + CircuitBreaker Resilience4j) autour de ReservationClient. */
@Service
public class ReservationGateway {

    private final ReservationClient reservationClient;

    public ReservationGateway(ReservationClient reservationClient) {
        this.reservationClient = reservationClient;
    }

    @CircuitBreaker(name = "reservationClient", fallbackMethod = "fallbackReservation")
    @Retry(name = "reservationClient")
    public ReservationDto getReservation(Long reservationId) {
        try {
            ReservationDto dto = reservationClient.getReservation(reservationId);
            if (dto == null) {
                throw new ResourceNotFoundException("Réservation introuvable : " + reservationId);
            }
            return dto;
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Réservation introuvable : " + reservationId);
        } catch (FeignException.Forbidden e) {
            throw new ForbiddenException("Accès refusé : cette réservation concerne le logement d'un autre propriétaire");
        }
    }

    @SuppressWarnings("unused")
    private ReservationDto fallbackReservation(Long reservationId, Throwable cause) {
        if (cause instanceof ResourceNotFoundException rnf) {
            throw rnf;
        }
        if (cause instanceof ForbiddenException forbidden) {
            throw forbidden;
        }
        throw new ServiceUnavailableException(
                "Service reservation-service indisponible (circuit breaker ou erreur réseau) : "
                        + (cause != null ? cause.getMessage() : "erreur inconnue"));
    }
}
