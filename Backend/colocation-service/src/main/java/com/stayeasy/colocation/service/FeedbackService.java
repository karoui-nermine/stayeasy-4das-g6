package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.FeedbackRequest;
import com.stayeasy.colocation.dto.FeedbackResponse;
import com.stayeasy.colocation.entity.Feedback;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.exception.ResourceNotFoundException;
import com.stayeasy.colocation.mapper.FeedbackMapper;
import com.stayeasy.colocation.repository.FeedbackRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;

@Service
public class FeedbackService {
    private final FeedbackRepository repository;
    private final FeedbackMapper mapper;
    private final SharedStayService stays;
    private final CurrentUserService currentUser;

    public FeedbackService(FeedbackRepository repository, FeedbackMapper mapper,
                           SharedStayService stays, CurrentUserService currentUser) {
        this.repository = repository;
        this.mapper = mapper;
        this.stays = stays;
        this.currentUser = currentUser;
    }

    public List<FeedbackResponse> findAll(Long sharedStayId) {
        if (sharedStayId == null) throw new BadRequestException("sharedStayId est obligatoire");
        stays.requireMemberOrOrganizer(stays.requireStay(sharedStayId));
        return repository.findBySharedStayIdOrderByIdDesc(sharedStayId).stream().map(mapper::toResponse).toList();
    }

    public FeedbackResponse findById(Long id) {
        Feedback feedback = getEntity(id);
        if (feedback.getUserId().equals(currentUser.id())) {
            currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        } else {
            stays.requireMemberOrOrganizer(stays.requireStay(feedback.getSharedStayId()));
        }
        return mapper.toResponse(feedback);
    }

    @Transactional
    public FeedbackResponse create(FeedbackRequest request) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        String userId = currentUser.id();
        SharedStay stay = stays.requireStay(request.getSharedStayId());
        if (!"ACCEPTED".equals(stays.requireMembershipStatus(stay.getId(), userId))) throw new ForbiddenException("Seuls les membres acceptés peuvent écrire un avis");
        ensureCompleted(stay);
        if (repository.existsBySharedStayIdAndUserId(stay.getId(), userId)) throw new ConflictException("Vous avez déjà laissé un avis pour ce séjour");
        Feedback feedback = mapper.toEntity(request);
        feedback.setId(null);
        feedback.setSharedStayId(stay.getId());
        feedback.setUserId(userId);
        return mapper.toResponse(repository.save(feedback));
    }

    @Transactional
    public FeedbackResponse update(Long id, FeedbackRequest request) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        Feedback feedback = getEntity(id);
        requireAuthor(feedback);
        if (!feedback.getSharedStayId().equals(request.getSharedStayId())) throw new BadRequestException("Un avis ne peut pas être déplacé vers un autre séjour");
        ensureCompleted(stays.requireStay(feedback.getSharedStayId()));
        feedback.setRating(request.getRating());
        feedback.setComment(request.getComment());
        return mapper.toResponse(repository.save(feedback));
    }

    @Transactional
    public void delete(Long id) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        Feedback feedback = getEntity(id);
        requireAuthor(feedback);
        repository.delete(feedback);
    }

    private Feedback getEntity(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Avis introuvable : " + id));
    }
    private void requireAuthor(Feedback feedback) {
        if (!feedback.getUserId().equals(currentUser.id())) throw new ForbiddenException("Seul l'auteur peut modifier ou supprimer cet avis");
    }
    private void ensureCompleted(SharedStay stay) {
        if (stay.getEndDate() == null || !stay.getEndDate().isBefore(LocalDate.now()) || "CANCELLED".equals(stay.getStatus())) {
            throw new ConflictException("Un avis ne peut être publié qu'après un séjour terminé");
        }
    }
}
