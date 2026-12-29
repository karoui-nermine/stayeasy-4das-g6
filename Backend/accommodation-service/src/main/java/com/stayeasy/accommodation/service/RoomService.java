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
import com.stayeasy.accommodation.security.CurrentUser;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class RoomService {

    private final RoomRepository repository;
    private final RoomMapper mapper;
    private final AccommodationRepository accommodationRepository;
    private final RoomProducer roomProducer;
    private final ReservationClient reservationClient;
    private final EventPublisher eventPublisher;
    private final CurrentUser currentUser;

    public RoomService(RoomRepository repository, RoomMapper mapper, AccommodationRepository accommodationRepository,
                       RoomProducer roomProducer, ReservationClient reservationClient,
                       EventPublisher eventPublisher, CurrentUser currentUser) {
        this.repository = repository;
        this.mapper = mapper;
        this.accommodationRepository = accommodationRepository;
        this.roomProducer = roomProducer;
        this.reservationClient = reservationClient;
        this.eventPublisher = eventPublisher;
        this.currentUser = currentUser;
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
            entity.setAccommodation(getManagedAccommodation(request.getAccommodationId()));
        }
        Room savedRoom = repository.save(entity);
        sendRoomAddedNotification(savedRoom);
        return mapper.toResponse(savedRoom);
    }

    public RoomResponse update(Long id, RoomRequest request) {
        Room entity = getManagedRoom(id);
        mapper.updateEntity(entity, request);
        if (request.getAccommodationId() != null) {
            entity.setAccommodation(getManagedAccommodation(request.getAccommodationId()));
        }
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional
    public void delete(Long id) {
        getManagedRoom(id);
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
        Accommodation accommodation = getManagedAccommodation(accommodationId);
        Room room = mapper.toEntity(request);
        room.setId(null);
        room.setAccommodation(accommodation);
        Room savedRoom = repository.save(room);
        sendRoomAddedNotification(savedRoom);
        return mapper.toResponse(savedRoom);
    }

    public RoomResponse updateStatus(Long id, String status) {
        Room room = currentUser.isInternalService() ? getEntity(id) : getManagedRoom(id);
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

    private Accommodation getManagedAccommodation(Long id) {
        Accommodation accommodation = getAccommodation(id);
        currentUser.checkCanManage(accommodation);
        return accommodation;
    }

    private Room getManagedRoom(Long id) {
        Room room = getEntity(id);
        getManagedAccommodation(room.getAccommodationId());
        return room;
    }

    private void sendRoomAddedNotification(Room room) {
        Accommodation accommodation = room.getAccommodation();
        if (accommodation == null) return;
        String message = "Nouvelle chambre ajoutée : " + room.getNumber()
                + " dans l'hébergement " + accommodation.getName();
        roomProducer.envoyerNotification(message);

        // Événement lu par MS6 Notification pour prévenir le propriétaire.
        Map<String, Object> payload = new HashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("roomId", room.getId());
        payload.put("number", room.getNumber());
        payload.put("name", accommodation.getName());
        payload.put("ownerId", accommodation.getOwnerId());
        eventPublisher.publish("room.created", payload);
    }
}
