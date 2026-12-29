package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.GroupVoteRequest;
import com.stayeasy.colocation.dto.GroupVoteResponse;
import com.stayeasy.colocation.dto.VoteResultsResponse;
import com.stayeasy.colocation.dto.VoteBallotResponse;
import com.stayeasy.colocation.entity.GroupVote;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.VoteBallot;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.exception.ResourceNotFoundException;
import com.stayeasy.colocation.mapper.GroupVoteMapper;
import com.stayeasy.colocation.repository.GroupVoteRepository;
import com.stayeasy.colocation.repository.VoteBallotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class GroupVoteService {
    private final GroupVoteRepository repository;
    private final VoteBallotRepository ballots;
    private final GroupVoteMapper mapper;
    private final SharedStayService stays;
    private final CurrentUserService currentUser;
    private final StayNotifier notifier;
    private final UserNames names;

    public GroupVoteService(GroupVoteRepository repository, VoteBallotRepository ballots,
                            GroupVoteMapper mapper, SharedStayService stays, CurrentUserService currentUser,
                            StayNotifier notifier, UserNames names) {
        this.repository = repository;
        this.ballots = ballots;
        this.mapper = mapper;
        this.stays = stays;
        this.currentUser = currentUser;
        this.notifier = notifier;
        this.names = names;
    }

    public List<GroupVoteResponse> findAll(Long sharedStayId) {
        if (sharedStayId == null) throw new BadRequestException("sharedStayId est obligatoire");
        stays.requireMemberOrOrganizer(stays.requireStay(sharedStayId));
        return repository.findBySharedStayIdOrderByDeadlineAsc(sharedStayId).stream().map(mapper::toResponse)
                .peek(v -> ballots.findByVoteIdAndUserId(v.getId(), currentUser.id()).ifPresent(b -> v.setMyChoice(b.getOptionLabel())))
                .toList();
    }

    public GroupVoteResponse findById(Long id) {
        GroupVote vote = getEntity(id);
        stays.requireMemberOrOrganizer(stays.requireStay(vote.getSharedStayId()));
        return mapper.toResponse(vote);
    }

    @Transactional
    public GroupVoteResponse create(GroupVoteRequest request) {
        SharedStay stay = stays.requireStay(request.getSharedStayId());
        stays.requireOrganizer(stay);
        stays.requirePlanningOpen(stay);
        validateVote(request, stay);
        GroupVote vote = mapper.toEntity(request);
        vote.setId(null);
        vote.setStatus("OPEN");
        GroupVote saved = repository.save(vote);
        notifier.group("vote-added", stay, Map.of("subject", saved.getTitle()));
        return mapper.toResponse(saved);
    }

    @Transactional
    public GroupVoteResponse update(Long id, GroupVoteRequest request) {
        GroupVote vote = getEntity(id);
        stays.requireOrganizer(stays.requireStay(vote.getSharedStayId()));
        ensureOpen(vote);
        if (!vote.getSharedStayId().equals(request.getSharedStayId())) throw new BadRequestException("Un vote ne peut pas être déplacé vers un autre séjour");
        SharedStay stay = stays.requireStay(vote.getSharedStayId());
        stays.requirePlanningOpen(stay);
        validateVote(request, stay);
        mapper.updateEntity(vote, request);
        GroupVote saved = repository.save(vote);
        notifier.group("vote-updated", stay, Map.of("subject", saved.getTitle()));
        return mapper.toResponse(saved);
    }

    @Transactional
    public void setStatus(Long id, String status) {
        GroupVote vote = getEntity(id);
        SharedStay stay = stays.requireStay(vote.getSharedStayId());
        stays.requireOrganizer(stay);
        ensureOpen(vote);
        if (!"CLOSED".equals(status) && !"CANCELLED".equals(status)) throw new BadRequestException("Statut de vote invalide");
        vote.setStatus(status);
        repository.save(vote);
        notifier.group("CLOSED".equals(status) ? "vote-closed" : "vote-cancelled", stay, Map.of("subject", vote.getTitle()));
    }

    @Transactional
    public void delete(Long id) {
        setStatus(id, "CANCELLED");
    }

    @Transactional
    public VoteBallotResponse cast(Long id, String option) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        GroupVote vote = getEntity(id);
        SharedStay stay = stays.requireStay(vote.getSharedStayId());
        stays.requireMemberOrOrganizer(stay);
        stays.requirePlanningOpen(stay);
        if ("CANCELLED".equals(vote.getStatus())) throw new ConflictException("Les résultats d'un vote annulé ne sont pas disponibles");
        if (!"ACCEPTED".equals(stays.requireMembershipStatus(stay.getId(), currentUser.id()))) {
            throw new ForbiddenException("Seuls les membres acceptés peuvent voter");
        }
        ensureOpen(vote);
        if (!vote.getDeadline().isAfter(LocalDateTime.now())) throw new ConflictException("La période de vote est terminée");
        String normalized = option == null ? "" : option.trim();
        if (!mapper.toResponse(vote).getOptions().contains(normalized)) throw new BadRequestException("Cette option n'existe pas dans le vote");
        VoteBallot ballot = ballots.findByVoteIdAndUserId(id, currentUser.id()).orElseGet(VoteBallot::new);
        ballot.setVoteId(id);
        ballot.setUserId(currentUser.id());
        ballot.setOptionLabel(normalized);
        ballot.setCastAt(LocalDateTime.now());
        boolean firstVote = ballot.getId() == null;
        VoteBallot saved = ballots.save(ballot);
        if (firstVote) {
            Map<String, Object> details = new HashMap<>(Map.of("subject", vote.getTitle()));
            String name = names.displayName(currentUser.id());
            if (name != null) details.put("actorName", name);
            notifier.organizer("vote-cast", stay, details);
        }
        VoteBallotResponse response = new VoteBallotResponse();
        response.setVoteId(id); response.setOption(saved.getOptionLabel()); response.setCastAt(saved.getCastAt());
        return response;
    }

    public VoteResultsResponse results(Long id) {
        GroupVote vote = getEntity(id);
        SharedStay stay = stays.requireStay(vote.getSharedStayId());
        stays.requireMemberOrOrganizer(stay);
        if ("OPEN".equals(vote.getStatus()) && (vote.getDeadline() == null || vote.getDeadline().isAfter(LocalDateTime.now()))) {
            throw new ConflictException("Les résultats seront disponibles à la clôture du vote");
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        mapper.toResponse(vote).getOptions().forEach(option -> counts.put(option, 0L));
        List<VoteBallot> submitted = ballots.findByVoteId(id);
        submitted.forEach(ballot -> counts.computeIfPresent(ballot.getOptionLabel(), (key, value) -> value + 1));
        VoteResultsResponse response = new VoteResultsResponse();
        response.setVoteId(id);
        response.setTotalBallots(submitted.size());
        response.setResults(counts);
        return response;
    }

    private GroupVote getEntity(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Vote introuvable : " + id));
    }

    private void ensureOpen(GroupVote vote) {
        if (!"OPEN".equals(vote.getStatus()) || vote.getDeadline() == null || !vote.getDeadline().isAfter(LocalDateTime.now())) {
            throw new ConflictException("Ce vote n'est plus ouvert");
        }
    }

    private void validateVote(GroupVoteRequest request, SharedStay stay) {
        if (request.getTitle() == null || request.getTitle().isBlank()) throw new BadRequestException("Le titre du vote est obligatoire");
        if (request.getDeadline() == null || !request.getDeadline().isAfter(LocalDateTime.now())) throw new BadRequestException("La clôture du vote doit être dans le futur");
        if (request.getOptions() == null || request.getOptions().size() < 2) throw new BadRequestException("Un vote doit proposer au moins deux options");
        List<String> options = request.getOptions().stream().map(String::trim).toList();
        if (options.stream().anyMatch(option -> option.isBlank() || option.contains("\n") || option.contains("\r")) || options.stream().distinct().count() != options.size()) {
            throw new BadRequestException("Les options doivent être non vides et uniques");
        }
        if (stay.getEndDate() != null && request.getDeadline().toLocalDate().isAfter(stay.getEndDate())) {
            throw new BadRequestException("La clôture du vote ne peut pas dépasser la fin du séjour");
        }
    }
}
