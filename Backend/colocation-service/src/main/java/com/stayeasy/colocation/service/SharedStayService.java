package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.AccommodationClient;
import com.stayeasy.colocation.dto.*;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayJoinRequest;
import com.stayeasy.colocation.entity.StayMember;
import com.stayeasy.colocation.entity.StayReservation;
import com.stayeasy.colocation.exception.*;
import com.stayeasy.colocation.mapper.SharedStayMapper;
import com.stayeasy.colocation.repository.ActivityRepository;
import com.stayeasy.colocation.repository.SharedStayRepository;
import com.stayeasy.colocation.repository.StayJoinRequestRepository;
import com.stayeasy.colocation.repository.StayMemberRepository;
import com.stayeasy.colocation.repository.StayReservationRepository;
import feign.FeignException;
import feign.RetryableException;
import feign.codec.DecodeException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SharedStayService {
    private final SharedStayRepository stays;
    private final StayMemberRepository members;
    private final StayJoinRequestRepository joinRequests;
    private final SharedStayMapper mapper;
    private final AccommodationClient accommodationClient;
    private final StayNotifier notifier;
    private final CurrentUserService currentUser;
    private final UserNames names;
    private final ActivityRepository activities;
    private final StayReservationRepository reservations;
    private final ReservationGateway reservationGateway;
    private final GroupBilling billing;

    public SharedStayService(SharedStayRepository stays, StayMemberRepository members,
                             StayJoinRequestRepository joinRequests, SharedStayMapper mapper,
                             AccommodationClient accommodationClient, StayNotifier notifier,
                             CurrentUserService currentUser, UserNames names, ActivityRepository activities,
                             StayReservationRepository reservations, ReservationGateway reservationGateway,
                             GroupBilling billing) {
        this.stays = stays;
        this.members = members;
        this.joinRequests = joinRequests;
        this.mapper = mapper;
        this.accommodationClient = accommodationClient;
        this.notifier = notifier;
        this.currentUser = currentUser;
        this.names = names;
        this.activities = activities;
        this.reservations = reservations;
        this.reservationGateway = reservationGateway;
        this.billing = billing;
    }

    public SharedStayPageResponse findAll(String experienceType, LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        requireColocationUser();
        if (page < 0 || size < 1 || size > 100) throw new BadRequestException("page doit être positif et size doit être entre 1 et 100");
        if (dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo)) throw new BadRequestException("dateFrom doit être antérieure ou égale à dateTo");
        if (experienceType != null && !List.of("NATURE", "BIEN_ETRE", "CULTURE", "AVENTURE", "DETENTE", "AUTRE").contains(experienceType.toUpperCase())) {
            throw new BadRequestException("experienceType invalide");
        }
        Page<SharedStayResponse> result = stays.searchOpen(experienceType, dateFrom, dateTo, LocalDate.now(),
                currentUser.id(),
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "startDate")))
                .map(mapper::toResponse);
        SharedStayPageResponse response = new SharedStayPageResponse();
        response.setItems(result.getContent()); response.setPage(result.getNumber()); response.setSize(result.getSize());
        response.setTotalElements(result.getTotalElements()); response.setTotalPages(result.getTotalPages());
        return response;
    }

    /** Consultation : l'administrateur voit les séjours, mais n'en crée pas et n'en rejoint pas. */
    public void requireColocationUser() { currentUser.requireAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE", "ADMIN"); }

    public SharedStayPageResponse findMine(int page, int size) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE");
        if (page < 0 || size < 1 || size > 100) throw new BadRequestException("page doit être positif et size doit être entre 1 et 100");
        Page<SharedStayResponse> result = stays.findByCreatorIdOrderByStartDateDesc(currentUser.id(), PageRequest.of(page, size))
                .map(mapper::toResponse);
        SharedStayPageResponse response = new SharedStayPageResponse();
        response.setItems(result.getContent()); response.setPage(result.getNumber()); response.setSize(result.getSize());
        response.setTotalElements(result.getTotalElements()); response.setTotalPages(result.getTotalPages());
        return response;
    }

    public SharedStayPageResponse findParticipating(int page, int size) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        if (page < 0 || size < 1 || size > 100) throw new BadRequestException("page doit être positif et size doit être entre 1 et 100");
        String userId = currentUser.id();
        List<Long> stayIds = members.findByUserIdAndMembershipStatus(userId, "ACCEPTED").stream()
                .map(StayMember::getSharedStayId).distinct().toList();
        List<SharedStayResponse> items = stays.findAllById(stayIds).stream()
                .filter(stay -> !userId.equals(stay.getCreatorId()))
                .map(this::finishIfEnded)
                .map(mapper::toResponse)
                .sorted(java.util.Comparator.comparing(SharedStayResponse::getStartDate,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .toList();
        int from = Math.min(page * size, items.size());
        int to = Math.min(from + size, items.size());
        SharedStayPageResponse response = new SharedStayPageResponse();
        response.setItems(items.subList(from, to)); response.setPage(page); response.setSize(size);
        response.setTotalElements(items.size()); response.setTotalPages((int) Math.ceil((double) items.size() / size));
        return response;
    }

    public List<JoinRequestResponse> findMyJoinRequests() {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        return joinRequests.findByUserIdAndStatusOrderByRequestedAtDesc(currentUser.id(), "PENDING")
                .stream().map(this::toJoinResponse).toList();
    }

    public SharedStayResponse findById(Long id) {
        requireColocationUser();
        return mapper.toResponse(getEntity(id));
    }

    public List<StayMemberResponse> findMembers(Long id) {
        SharedStay stay = getEntity(id);
        requireMemberOrOrganizer(stay);
        return members.findBySharedStayId(id).stream()
                .filter(member -> "ACCEPTED".equals(member.getMembershipStatus()))
                .map(mapper::toResponse)
                .map(this::addProfileName).toList();
    }

    @Transactional
    public SharedStayResponse create(SharedStayRequest request) {
        validateStay(request);
        String creatorId = currentUser.id();
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE");
        AccommodationDto accommodation = fetchAccommodation(request.getAccommodationId());
        validateAccommodationForStay(accommodation, request, creatorId);

        SharedStay stay = mapper.toEntity(request);
        stay.setId(null);
        stay.setCreatorId(creatorId);
        stay.setStatus(request.getMaxParticipants() == 1 ? "FULL" : "OPEN");
        stay.setCurrentParticipants(1);
        SharedStay saved = stays.save(stay);

        StayMember organizer = new StayMember();
        organizer.setSharedStayId(saved.getId());
        organizer.setUserId(creatorId);
        organizer.setRole("ORGANIZER");
        organizer.setMembershipStatus("ACCEPTED");
        organizer.setJoinDate(LocalDate.now());
        members.save(organizer);
        return mapper.toResponse(saved);
    }

    @Transactional
    public SharedStayResponse update(Long id, SharedStayRequest request) {
        validateStay(request);
        SharedStay stay = getEntityForUpdate(id);
        requireOrganizer(stay);
        if (!"OPEN".equals(stay.getStatus()) || !stay.getStartDate().isAfter(LocalDate.now())) {
            throw new ConflictException("Seul un séjour ouvert et pas encore commencé peut être modifié");
        }
        if (!stay.getAccommodationId().equals(request.getAccommodationId()) || currentUser.hasRole("PROPRIETAIRE")) {
            AccommodationDto accommodation = fetchAccommodation(request.getAccommodationId());
            validateAccommodationForStay(accommodation, request, currentUser.id());
        }
        if (request.getMaxParticipants() < stay.getCurrentParticipants()) {
            throw new ConflictException("La capacité ne peut pas être inférieure au nombre de participants déjà acceptés");
        }
        checkDatesCanChange(stay, request);
        stay.setTitle(request.getTitle().trim());
        stay.setDescription(request.getDescription());
        stay.setStartDate(request.getStartDate());
        stay.setEndDate(request.getEndDate());
        stay.setMaxParticipants(request.getMaxParticipants());
        stay.setExperienceType(request.getExperienceType().trim().toUpperCase());
        stay.setAccommodationId(request.getAccommodationId());
        if (stay.getCurrentParticipants() >= stay.getMaxParticipants()) stay.setStatus("FULL");
        SharedStay saved = stays.save(stay);
        notifier.group("updated", saved, Map.of());
        return mapper.toResponse(saved);
    }

    @Transactional
    public SharedStayResponse updateStatus(Long id, String status) {
        SharedStay stay = getEntityForUpdate(id);
        requireOrganizer(stay);
        if (!"CLOSED".equals(status) && !"CANCELLED".equals(status)) {
            throw new BadRequestException("Le statut demandé n'est pas une transition autorisée");
        }
        if ("COMPLETED".equals(stay.getStatus()) || "CANCELLED".equals(stay.getStatus())) {
            throw new ConflictException("Ce séjour est déjà terminé");
        }
        if (status.equals(stay.getStatus())) throw new ConflictException("Ce séjour est déjà clôturé");
        // Ceux qui attendent une réponse sont prévenus aussi : leur demande ne peut plus être acceptée.
        List<String> recipients = new ArrayList<>(notifier.participants(stay));
        joinRequests.findBySharedStayIdAndStatusOrderByRequestedAtAsc(id, "PENDING").forEach(r -> recipients.add(r.getUserId()));
        if ("CANCELLED".equals(status)) {
            for (StayReservation reservation : activeReservations(stay)) {
                reservation.setStatus(reservationGateway.cancel(reservation.getReservationId()).getStatus());
                reservations.save(reservation);
            }
        }
        stay.setStatus(status);
        SharedStay saved = stays.save(stay);
        notifier.send("CANCELLED".equals(status) ? "cancelled" : "closed", saved, true, recipients, Map.of());
        return mapper.toResponse(saved);
    }

    @Transactional
    public JoinRequestResponse requestToJoin(Long id) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        String userId = currentUser.id();
        SharedStay stay = getEntityForUpdate(id);
        ensureOpenAndUpcoming(stay);
        if (stay.getCreatorId().equals(userId)) throw new ConflictException("L'organisateur fait déjà partie du séjour");
        if (members.existsBySharedStayIdAndUserIdAndMembershipStatus(id, userId, "ACCEPTED")) {
            throw new ConflictException("Vous êtes déjà membre de ce séjour");
        }
        var existing = joinRequests.findBySharedStayIdAndUserId(id, userId);
        if (existing.isPresent()) {
            StayJoinRequest request = existing.get();
            if (!"CANCELLED".equals(request.getStatus())) throw new ConflictException("Une demande existe déjà pour ce séjour");
            request.setStatus("PENDING"); request.setRequestedAt(LocalDateTime.now()); request.setDecidedAt(null);
            notifier.organizer("requested", stay, about(userId, true));
            return toJoinResponse(joinRequests.save(request));
        }
        StayJoinRequest request = new StayJoinRequest();
        request.setSharedStayId(id);
        request.setUserId(userId);
        request.setStatus("PENDING");
        notifier.organizer("requested", stay, about(userId, true));
        return toJoinResponse(joinRequests.save(request));
    }

    public List<JoinRequestResponse> findJoinRequests(Long id, String status) {
        SharedStay stay = getEntity(id);
        requireOrganizer(stay);
        if (status == null || status.isBlank()) status = "PENDING";
        if (!List.of("PENDING", "APPROVED", "REJECTED", "CANCELLED").contains(status)) {
            throw new BadRequestException("Filtre status invalide");
        }
        return joinRequests.findBySharedStayIdAndStatusOrderByRequestedAtAsc(id, status)
                .stream().map(this::toJoinResponse).map(this::addProfileName).toList();
    }

    @Transactional
    public void cancelJoinRequest(Long requestId) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        StayJoinRequest initial = joinRequests.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande d'adhésion introuvable : " + requestId));
        SharedStay stay = getEntityForUpdate(initial.getSharedStayId());
        StayJoinRequest request = joinRequests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande d'adhésion introuvable : " + requestId));
        if (!request.getUserId().equals(currentUser.id())) throw new ForbiddenException("Seul le demandeur peut annuler sa demande");
        if (!"PENDING".equals(request.getStatus())) throw new ConflictException("Seule une demande en attente peut être annulée");
        request.setStatus("CANCELLED"); request.setDecidedAt(LocalDateTime.now());
        joinRequests.save(request);
        notifier.organizer("request-cancelled", stay, about(request.getUserId(), false));
    }

    @Transactional
    public JoinRequestResponse decideJoinRequest(Long requestId, String decision) {
        StayJoinRequest initial = joinRequests.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande d'adhésion introuvable : " + requestId));
        SharedStay stay = getEntityForUpdate(initial.getSharedStayId());
        StayJoinRequest request = joinRequests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande d'adhésion introuvable : " + requestId));
        requireOrganizer(stay);
        if (!"PENDING".equals(request.getStatus())) throw new ConflictException("Cette demande a déjà été traitée");
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) throw new BadRequestException("Décision invalide");

        request.setDecidedAt(LocalDateTime.now());
        request.setStatus("APPROVE".equals(decision) ? "APPROVED" : "REJECTED");
        if ("APPROVE".equals(decision)) {
            ensureOpenAndUpcoming(stay);
            int count = stay.getCurrentParticipants() == null ? 0 : stay.getCurrentParticipants();
            if (count >= stay.getMaxParticipants()) throw new ConflictException("Le séjour a atteint sa capacité maximale");
            StayMember member = new StayMember();
            member.setSharedStayId(stay.getId());
            member.setUserId(request.getUserId());
            member.setRole("MEMBER");
            member.setMembershipStatus("ACCEPTED");
            member.setJoinDate(LocalDate.now());
            members.save(member);
            stay.setCurrentParticipants(count + 1);
            if (stay.getCurrentParticipants() >= stay.getMaxParticipants()) stay.setStatus("FULL");
            stays.save(stay);
            notifier.group("joined", stay, about(request.getUserId(), true));
            billing.requestAll(stay);
        } else {
            notifier.person("rejected", stay, request.getUserId());
        }
        return toJoinResponse(joinRequests.save(request));
    }

    @Transactional
    public void leave(Long id) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        String userId = currentUser.id();
        SharedStay stay = getEntityForUpdate(id);
        if (stay.getCreatorId().equals(userId)) throw new ConflictException("L'organisateur doit fermer ou annuler le séjour");
        StayMember member = members.findBySharedStayIdAndUserId(id, userId)
                .filter(m -> "ACCEPTED".equals(m.getMembershipStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Vous n'êtes pas membre de ce séjour"));
        members.delete(member);
        int count = Math.max(1, (stay.getCurrentParticipants() == null ? 1 : stay.getCurrentParticipants()) - 1);
        stay.setCurrentParticipants(count);
        if ("FULL".equals(stay.getStatus()) && count < stay.getMaxParticipants() && stay.getStartDate().isAfter(LocalDate.now())) {
            stay.setStatus("OPEN");
        }
        stays.save(stay);
        // Peut redemander à venir plus tard : sa demande acceptée ne le bloque plus.
        joinRequests.findBySharedStayIdAndUserId(id, userId).ifPresent(r -> { r.setStatus("CANCELLED"); joinRequests.save(r); });
        notifier.group("left", stay, about(userId, false));
        billing.requestAll(stay);
    }

    public MatchResponse match(MatchRequest request) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT");
        SharedStay stay = getEntity(request.getSharedStayId());
        AccommodationDto accommodation = fetchAccommodation(stay.getAccommodationId());
        if (accommodation.getPricePerNight() == null) throw new BadGatewayException("Accommodation n'a pas retourné le prix par nuit");
        List<String> preferences = request.getPreferences() == null ? List.of() : request.getPreferences();
        boolean preferenceProvided = !preferences.isEmpty();
        boolean budgetProvided = request.getBudgetMax() != null;
        if (!preferenceProvided && !budgetProvided) {
            throw new BadRequestException("Choisissez au moins une préférence ou renseignez votre budget");
        }
        boolean experienceMatches = preferences.stream().anyMatch(p -> p.equalsIgnoreCase(stay.getExperienceType()));
        int capacity = stay.getMaxParticipants() == null ? 0 : stay.getMaxParticipants();
        double estimatedPricePerTraveler = capacity > 0
                ? accommodation.getPricePerNight().doubleValue() / capacity
                : Double.POSITIVE_INFINITY;
        double budgetFit = !budgetProvided ? 0 : estimatedPricePerTraveler <= 0 ? 100
                : Math.min(100, request.getBudgetMax() / estimatedPricePerTraveler * 100);
        double weightedScore;
        if (preferenceProvided && budgetProvided) {
            weightedScore = (experienceMatches ? 60 : 0) + budgetFit * 0.40;
        } else if (preferenceProvided) {
            weightedScore = experienceMatches ? 100 : 0;
        } else {
            weightedScore = budgetFit;
        }
        int score = (int) Math.round(Math.max(0, Math.min(100, weightedScore)));
        List<String> reasons = new java.util.ArrayList<>();
        if (preferenceProvided) reasons.add(experienceMatches
                ? "Le type de séjour correspond à vos envies (60 % du score)"
                : "Le type de séjour ne correspond à aucune envie sélectionnée (0 % sur ce critère)");
        if (budgetProvided) reasons.add(String.format(java.util.Locale.FRANCE,
                budgetFit >= 100 ? "Budget adapté : environ %.2f TND/personne/nuit (40 %% du score)"
                        : "Budget partiellement adapté : environ %.2f TND/personne/nuit (score réduit au prorata)",
                estimatedPricePerTraveler));
        MatchResponse response = new MatchResponse();
        response.setSharedStayId(stay.getId());
        response.setScore(score);
        response.setReasons(reasons);
        return response;
    }

    public SharedStay requireStay(Long id) { return getEntity(id); }
    public SharedStay requireStayForUpdate(Long id) { return getEntityForUpdate(id); }
    public String requireMembershipStatus(Long stayId, String userId) {
        return members.findBySharedStayIdAndUserId(stayId, userId)
                .map(StayMember::getMembershipStatus)
                .orElseThrow(() -> new ForbiddenException("Vous n'êtes pas membre de ce séjour"));
    }
    public void requireOrganizer(SharedStay stay) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE");
        if (!stay.getCreatorId().equals(currentUser.id())) throw new ForbiddenException("Seul l'organisateur peut effectuer cette action");
    }
    public void requireMemberOrOrganizer(SharedStay stay) {
        currentUser.requireAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE");
        if (!stay.getCreatorId().equals(currentUser.id()) &&
                !members.existsBySharedStayIdAndUserIdAndMembershipStatus(stay.getId(), currentUser.id(), "ACCEPTED")) {
            throw new ForbiddenException("Rejoignez ce séjour pour accéder à ses détails privés");
        }
    }
    /** « Clôturé » ferme seulement les inscriptions : le groupe continue ses votes et ses activités. */
    public void requirePlanningOpen(SharedStay stay) {
        if (!List.of("OPEN", "FULL", "CLOSED").contains(stay.getStatus()) ||
                (stay.getEndDate() != null && stay.getEndDate().isBefore(LocalDate.now()))) {
            throw new ConflictException("Le séjour n'est plus actif pour cette action");
        }
    }

    private SharedStay getEntity(Long id) {
        SharedStay stay = stays.findById(id).orElseThrow(() -> new ResourceNotFoundException("Séjour partagé introuvable : " + id));
        return finishIfEnded(stay);
    }
    private SharedStay getEntityForUpdate(Long id) {
        SharedStay stay = stays.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Séjour partagé introuvable : " + id));
        return finishIfEnded(stay);
    }
    private SharedStay finishIfEnded(SharedStay stay) {
        if (stay.getEndDate() != null && stay.getEndDate().isBefore(LocalDate.now()) && !"CANCELLED".equals(stay.getStatus()) && !"COMPLETED".equals(stay.getStatus())) {
            stay.setStatus("COMPLETED");
            return stays.save(stay);
        }
        return stay;
    }
    private void ensureOpenAndUpcoming(SharedStay stay) {
        if (!"OPEN".equals(stay.getStatus())) throw new ConflictException("Ce séjour n'accepte plus de demandes");
        if (stay.getStartDate() == null || !stay.getStartDate().isAfter(LocalDate.now())) throw new ConflictException("Impossible de rejoindre un séjour déjà commencé");
        if (stay.getCurrentParticipants() != null && stay.getMaxParticipants() != null && stay.getCurrentParticipants() >= stay.getMaxParticipants()) {
            throw new ConflictException("Le séjour a atteint sa capacité maximale");
        }
    }
    private void validateStay(SharedStayRequest request) {
        if (request.getStartDate() == null || request.getEndDate() == null) throw new BadRequestException("Les dates de début et de fin sont obligatoires");
        if (request.getStartDate().isBefore(LocalDate.now())) throw new BadRequestException("La date de début ne peut pas être dans le passé");
        if (request.getEndDate().isBefore(request.getStartDate())) throw new BadRequestException("La date de fin doit être égale ou postérieure à la date de début");
        if (request.getMaxParticipants() == null || request.getMaxParticipants() < 1) throw new BadRequestException("La capacité maximale doit être au moins 1");
        if (request.getTitle() == null || request.getTitle().isBlank()) throw new BadRequestException("Le titre est obligatoire");
        if (request.getExperienceType() == null || request.getExperienceType().isBlank()) throw new BadRequestException("Le type d'expérience est obligatoire");
        if (request.getAccommodationId() == null) throw new BadRequestException("L'hébergement est obligatoire");
    }
    /** Une chambre réservée ou une activité prévue garderait les anciennes dates : on le dit au lieu de les perdre. */
    private void checkDatesCanChange(SharedStay stay, SharedStayRequest request) {
        boolean sameDates = stay.getStartDate().equals(request.getStartDate()) && stay.getEndDate().equals(request.getEndDate());
        if (sameDates && stay.getAccommodationId().equals(request.getAccommodationId())) return;
        if (!activeReservations(stay).isEmpty()) {
            throw new ConflictException("Une chambre est réservée pour ce groupe : annulez sa réservation avant de changer les dates ou l'hébergement");
        }
        activities.findBySharedStayIdOrderByActivityDateAsc(stay.getId()).stream()
                .filter(a -> a.getActivityDate().toLocalDate().isBefore(request.getStartDate()) || a.getActivityDate().toLocalDate().isAfter(request.getEndDate()))
                .findFirst().ifPresent(a -> {
                    throw new ConflictException("L'activité « " + a.getTitle() + " » serait en dehors du séjour : changez d'abord sa date");
                });
    }
    private void validateAccommodationForStay(AccommodationDto accommodation, SharedStayRequest request, String actorId) {
        if (accommodation == null || accommodation.getId() == null || !accommodation.getId().equals(request.getAccommodationId())) {
            throw new BadGatewayException("Accommodation a retourné un hébergement invalide");
        }
        if (accommodation.getStatus() != null && !"ACTIVE".equalsIgnoreCase(accommodation.getStatus())) {
            throw new ConflictException("Seul un hébergement actif peut être utilisé pour un séjour partagé");
        }
        if (accommodation.getMaxCapacity() != null && request.getMaxParticipants() > accommodation.getMaxCapacity()) {
            throw new BadRequestException("La capacité du groupe dépasse la capacité de l'hébergement");
        }
        if (currentUser.hasRole("PROPRIETAIRE") && !actorId.equals(accommodation.getOwnerId())) {
            throw new ForbiddenException("Un propriétaire ne peut publier que pour son propre hébergement");
        }
    }
    private JoinRequestResponse toJoinResponse(StayJoinRequest request) {
        JoinRequestResponse response = new JoinRequestResponse();
        response.setId(request.getId()); response.setSharedStayId(request.getSharedStayId());
        response.setUserId(request.getUserId()); response.setStatus(request.getStatus());
        response.setRequestedAt(request.getRequestedAt()); response.setDecidedAt(request.getDecidedAt());
        return response;
    }
    private StayMemberResponse addProfileName(StayMemberResponse response) {
        UserProfileDto profile = names.find(response.getUserId());
        if (profile != null) {
            response.setFirstName(profile.getPrenom()); response.setLastName(profile.getNom());
            response.setDisplayName(names.displayName(profile));
        }
        return response;
    }
    private JoinRequestResponse addProfileName(JoinRequestResponse response) {
        UserProfileDto profile = names.find(response.getUserId());
        if (profile != null) {
            response.setFirstName(profile.getPrenom()); response.setLastName(profile.getNom());
            response.setDisplayName(names.displayName(profile));
        }
        return response;
    }
    /** La personne concernée par l'événement, avec son nom s'il est connu. */
    private Map<String, Object> about(String userId, boolean notifyThem) {
        Map<String, Object> details = new HashMap<>();
        if (notifyThem) details.put("userId", userId);
        String name = names.displayName(userId);
        if (name != null) details.put("actorName", name);
        return details;
    }
    private List<StayReservation> activeReservations(SharedStay stay) {
        return reservations.findBySharedStayIdOrderByIdDesc(stay.getId()).stream().filter(StayReservation::isActive).toList();
    }
    private AccommodationDto fetchAccommodation(Long id) {
        try { return accommodationClient.get(id); }
        catch (FeignException.NotFound e) { throw new ResourceNotFoundException("Hébergement introuvable : " + id); }
        catch (RetryableException e) { throw new ServiceUnavailableException("Service Accommodation indisponible"); }
        catch (DecodeException e) { throw new BadGatewayException("Réponse invalide du service Accommodation"); }
        catch (FeignException e) {
            if (e.status() == 503) throw new ServiceUnavailableException("Service Accommodation indisponible");
            throw new BadGatewayException("Erreur du service Accommodation (HTTP " + e.status() + ")");
        }
    }
}
