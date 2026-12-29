package com.stayeasy.accommodation.service;

import com.stayeasy.accommodation.client.ReservationClient;
import com.stayeasy.accommodation.dto.AccommodationRequest;
import com.stayeasy.accommodation.dto.AccommodationResponse;
import com.stayeasy.accommodation.entity.Accommodation;
import com.stayeasy.accommodation.entity.Room;
import com.stayeasy.accommodation.exception.ConflictException;
import com.stayeasy.accommodation.exception.ResourceNotFoundException;
import com.stayeasy.accommodation.exception.ServiceUnavailableException;
import com.stayeasy.accommodation.mapper.AccommodationMapper;
import com.stayeasy.accommodation.repository.AccommodationRepository;
import com.stayeasy.accommodation.repository.RoomRepository;
import feign.FeignException;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.ExampleMatcher;
import org.springframework.stereotype.Service;
import com.stayeasy.accommodation.security.CurrentUser;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AccommodationService {

    private final AccommodationRepository repository;
    private final AccommodationMapper mapper;
    private final RoomRepository roomRepository;
    private final ReservationClient reservationClient;
    private final EventPublisher eventPublisher;
    private final CurrentUser currentUser;

    public AccommodationService(AccommodationRepository repository, AccommodationMapper mapper,
                                RoomRepository roomRepository, ReservationClient reservationClient,
                                EventPublisher eventPublisher, CurrentUser currentUser) {
        this.repository = repository;
        this.mapper = mapper;
        this.roomRepository = roomRepository;
        this.reservationClient = reservationClient;
        this.eventPublisher = eventPublisher;
        this.currentUser = currentUser;
    }

    public List<AccommodationResponse> findAll(String city, String type) {
        Accommodation probe = new Accommodation();
        probe.setCity(city);
        probe.setType(type);
        ExampleMatcher matcher = ExampleMatcher.matching().withIgnorePaths("id", "name", "description", "address", "maxCapacity", "pricePerNight", "ownerId", "status");
        return repository.findAll(Example.of(probe, matcher)).stream().map(mapper::toResponse).toList();
    }

    public AccommodationResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
    }

    public Accommodation getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Accommodation introuvable : " + id));
    }

    public AccommodationResponse create(AccommodationRequest request) {
        Accommodation entity = mapper.toEntity(request);
        entity.setId(null);
        if (!currentUser.isAdmin()) entity.setOwnerId(currentUser.id());
        Accommodation saved = repository.save(entity);
        publishEvent("accommodation.created", saved);
        return mapper.toResponse(saved);
    }

    public AccommodationResponse update(Long id, AccommodationRequest request) {
        Accommodation entity = getEntity(id);
        currentUser.checkCanManage(entity);
        String ownerId = entity.getOwnerId();
        mapper.updateEntity(entity, request);
        if (!currentUser.isAdmin()) entity.setOwnerId(ownerId);
        Accommodation saved = repository.save(entity);
        publishEvent("accommodation.updated", saved);
        return mapper.toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Accommodation accommodation = getEntity(id);
        currentUser.checkCanManage(accommodation);
        List<Room> rooms = roomRepository.findByAccommodationId(id);
        List<Long> roomIds = rooms.stream().map(Room::getId).toList();

        if (!roomIds.isEmpty()) {
            boolean hasUpcomingReservations;
            try {
                hasUpcomingReservations = reservationClient.hasUpcomingReservations(roomIds);
            } catch (FeignException e) {
                throw new ServiceUnavailableException("Service Reservation indisponible");
            }
            if (hasUpcomingReservations) {
                throw new ConflictException("Suppression impossible : une réservation à venir concerne cet hébergement");
            }
        }

        roomRepository.deleteByAccommodationId(id);
        repository.deleteById(id);
        publishEvent("accommodation.deleted", accommodation);
    }

    /** ownerId permet à MS6 Notification de savoir quel propriétaire prévenir ; eventId évite les doublons. */
    private void publishEvent(String routingKey, Accommodation accommodation) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("accommodationId", accommodation.getId());
        payload.put("name", accommodation.getName());
        payload.put("ownerId", accommodation.getOwnerId());
        eventPublisher.publish(routingKey, payload);
    }
}
