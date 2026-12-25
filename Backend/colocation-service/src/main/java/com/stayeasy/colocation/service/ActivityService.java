package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.ActivityParticipantResponse;
import com.stayeasy.colocation.dto.ActivityRequest;
import com.stayeasy.colocation.dto.ActivityResponse;
import com.stayeasy.colocation.entity.Activity;
import com.stayeasy.colocation.entity.ActivityParticipant;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.exception.ResourceNotFoundException;
import com.stayeasy.colocation.mapper.ActivityMapper;
import com.stayeasy.colocation.repository.ActivityParticipantRepository;
import com.stayeasy.colocation.repository.ActivityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ActivityService {
    private final ActivityRepository repository;
    private final ActivityParticipantRepository participants;
    private final ActivityMapper mapper;
    private final SharedStayService stays;
    private final CurrentUserService currentUser;

    public ActivityService(ActivityRepository repository, ActivityParticipantRepository participants,
                           ActivityMapper mapper, SharedStayService stays, CurrentUserService currentUser) {
        this.repository = repository;
        this.participants = participants;
        this.mapper = mapper;
        this.stays = stays;
        this.currentUser = currentUser;
    }

    public List<ActivityResponse> findAll(Long sharedStayId) {
        if (sharedStayId == null) throw new BadRequestException("sharedStayId est obligatoire");
        SharedStay stay = stays.requireStay(sharedStayId);
        stays.requireMemberOrOrganizer(stay);
        return repository.findBySharedStayIdOrderByActivityDateAsc(sharedStayId).stream().map(mapper::toResponse).toList();
    }

    public ActivityResponse findById(Long id) {
        Activity activity = getEntity(id);
        stays.requireMemberOrOrganizer(stays.requireStay(activity.getSharedStayId()));
        return mapper.toResponse(activity);
    }

    @Transactional
    public ActivityResponse create(ActivityRequest request) {
        SharedStay stay = stays.requireStay(request.getSharedStayId());
        stays.requireOrganizer(stay);
        stays.requirePlanningOpen(stay);
        validateForStay(request, stay);
        Activity entity = mapper.toEntity(request);
        entity.setId(null);
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional
    public ActivityResponse update(Long id, ActivityRequest request) {
        Activity entity = getEntity(id);
        SharedStay originalStay = stays.requireStay(entity.getSharedStayId());
        stays.requireOrganizer(originalStay);
        if (entity.getActivityDate() != null && entity.getActivityDate().isBefore(LocalDateTime.now())) throw new ConflictException("Une activité commencée ne peut plus être modifiée");
        SharedStay newStay = stays.requireStay(request.getSharedStayId());
        stays.requireOrganizer(newStay);
        stays.requirePlanningOpen(newStay);
        validateForStay(request, newStay);
        mapper.updateEntity(entity, request);
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional
    public void delete(Long id) {
        Activity entity = getEntity(id);
        stays.requireOrganizer(stays.requireStay(entity.getSharedStayId()));
        if (entity.getActivityDate() != null && entity.getActivityDate().isBefore(LocalDateTime.now())) throw new ConflictException("Une activité déjà commencée ne peut plus être annulée");
        participants.deleteByActivityId(id);
        repository.delete(entity);
    }

    public List<ActivityParticipantResponse> findParticipants(Long id) {
        Activity activity = getEntity(id);
        stays.requireMemberOrOrganizer(stays.requireStay(activity.getSharedStayId()));
        return participants.findByActivityIdOrderByRegisteredAtAsc(id).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ActivityParticipantResponse register(Long id) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        Activity activity = getEntity(id);
        SharedStay stay = stays.requireStay(activity.getSharedStayId());
        stays.requireMemberOrOrganizer(stay);
        stays.requirePlanningOpen(stay);
        if (!memberships(stay.getId(), currentUser.id())) throw new ForbiddenException("Seuls les membres acceptés peuvent s'inscrire");
        if (!activity.getActivityDate().isAfter(LocalDateTime.now())) throw new ConflictException("Les inscriptions sont fermées car l'activité a commencé");
        if (participants.findByActivityIdAndUserId(id, currentUser.id()).isPresent()) throw new ConflictException("Vous êtes déjà inscrit à cette activité");
        ActivityParticipant participant = new ActivityParticipant();
        participant.setActivityId(id);
        participant.setUserId(currentUser.id());
        return toResponse(participants.save(participant));
    }

    @Transactional
    public void cancelRegistration(Long id) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        Activity activity = getEntity(id);
        if (!activity.getActivityDate().isAfter(LocalDateTime.now())) throw new ConflictException("Une inscription ne peut plus être annulée après le début de l'activité");
        ActivityParticipant participant = participants.findByActivityIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        participants.delete(participant);
    }

    private Activity getEntity(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Activité introuvable : " + id));
    }

    private boolean memberships(Long stayId, String userId) {
        return "ACCEPTED".equals(stays.requireMembershipStatus(stayId, userId));
    }

    private void validateForStay(ActivityRequest request, SharedStay stay) {
        if (request.getTitle() == null || request.getTitle().isBlank()) throw new BadRequestException("Le titre est obligatoire");
        if (request.getActivityDate() == null) throw new BadRequestException("La date de l'activité est obligatoire");
        if (request.getActivityDate().isBefore(LocalDateTime.now())) throw new BadRequestException("La date de l'activité doit être dans le futur");
        if (request.getActivityDate().toLocalDate().isBefore(stay.getStartDate()) || request.getActivityDate().toLocalDate().isAfter(stay.getEndDate())) {
            throw new BadRequestException("L'activité doit avoir lieu pendant les dates du séjour");
        }
    }

    private ActivityParticipantResponse toResponse(ActivityParticipant p) {
        ActivityParticipantResponse response = new ActivityParticipantResponse();
        response.setId(p.getId()); response.setActivityId(p.getActivityId()); response.setUserId(p.getUserId()); response.setRegisteredAt(p.getRegisteredAt());
        return response;
    }
}
