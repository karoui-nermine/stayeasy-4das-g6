package com.stayeasy.accommodation.service;

import com.stayeasy.accommodation.client.ReservationClient;
import com.stayeasy.accommodation.dto.RoomRequest;
import com.stayeasy.accommodation.dto.RoomResponse;
import com.stayeasy.accommodation.entity.Room;
import com.stayeasy.accommodation.exception.ConflictException;
import com.stayeasy.accommodation.exception.ResourceNotFoundException;
import com.stayeasy.accommodation.exception.ServiceUnavailableException;
import com.stayeasy.accommodation.mapper.RoomMapper;
import com.stayeasy.accommodation.repository.RoomRepository;
import com.stayeasy.accommodation.exception.BadRequestException;
import com.stayeasy.accommodation.repository.AccommodationRepository;
import com.stayeasy.accommodation.entity.Accommodation;
import com.stayeasy.accommodation.producer.RoomProducer;
import feign.FeignException;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RoomService {

    private final RoomRepository repository;
    private final RoomMapper mapper;
    private final AccommodationRepository accommodationRepository;
    private final RoomProducer roomProducer;
    private final ReservationClient reservationClient;

    public RoomService(RoomRepository repository, RoomMapper mapper, AccommodationRepository accommodationRepository,
                       RoomProducer roomProducer, ReservationClient reservationClient) {
        this.repository = repository;
        this.mapper = mapper;
        this.accommodationRepository = accommodationRepository;
        this.roomProducer = roomProducer;
        this.reservationClient = reservationClient;
    }

    public List<RoomResponse> findAll(Long accommodationId) {
        if (accommodationId != null) {
            checkAccommodation(accommodationId);
            return repository.findByAccommodationId(accommodationId).stream().map(mapper::toResponse).toList();
        }
        return repository.findAll().stream().map(mapper::toResponse).toList();
    }

    public RoomResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
    }

    public Room getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Room introuvable : " + id));
    }

    public RoomResponse create(RoomRequest request) {
        Room entity = mapper.toEntity(request);
        entity.setId(null);
        if (request.getAccommodationId() != null) {
            entity.setAccommodation(getAccommodation(request.getAccommodationId()));
        }
        Room savedRoom = repository.save(entity);
        sendRoomAddedNotification(savedRoom);
        return mapper.toResponse(savedRoom);
    }

    public RoomResponse update(Long id, RoomRequest request) {
        Room entity = getEntity(id);
        mapper.updateEntity(entity, request);
        if (request.getAccommodationId() != null) {
            entity.setAccommodation(getAccommodation(request.getAccommodationId()));
        }
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        boolean hasUpcomingReservations;
        try {
            hasUpcomingReservations = reservationClient.hasUpcomingReservations(List.of(id));
        } catch (FeignException e) {
            throw new ServiceUnavailableException("Service Reservation indisponible");
        }
        if (hasUpcomingReservations) {
            throw new ConflictException("Suppression impossible : une réservation à venir concerne cette chambre");
        }
        repository.deleteById(id);
    }

    private static final Set<String> STATUSES =
            Set.of("DISPONIBLE", "OCCUPEE", "EN_MAINTENANCE", "HORS_SERVICE", "PARTAGEE");

    public List<RoomResponse> findByAccommodation(Long accommodationId) {
        checkAccommodation(accommodationId);
        return repository.findByAccommodationId(accommodationId).stream().map(mapper::toResponse).toList();
    }

    public RoomResponse addToAccommodation(Long accommodationId, RoomRequest request) {
        Accommodation accommodation = getAccommodation(accommodationId);
        Room room = mapper.toEntity(request);
        room.setId(null);
        room.setAccommodation(accommodation);
        Room savedRoom = repository.save(room);
        sendRoomAddedNotification(savedRoom);
        return mapper.toResponse(savedRoom);
    }

    public RoomResponse updateStatus(Long id, String status) {
        Room room = getEntity(id);
        if (status == null || !STATUSES.contains(status)) {
            throw new BadRequestException("Statut invalide");
        }
        room.setStatus(status);
        return mapper.toResponse(repository.save(room));
    }

    private void checkAccommodation(Long id) {
        if (!accommodationRepository.existsById(id)) {
            throw new ResourceNotFoundException("Hébergement introuvable : " + id);
        }
    }

    private Accommodation getAccommodation(Long id) {
        return accommodationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hébergement introuvable : " + id));
    }

    private void sendRoomAddedNotification(Room room) {
        String message = "Nouvelle chambre ajoutée : " + room.getNumber()
                + " dans l'hébergement " + room.getAccommodation().getName();
        roomProducer.envoyerNotification(message);
    }
}
