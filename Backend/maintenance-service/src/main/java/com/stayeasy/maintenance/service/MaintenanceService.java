package com.stayeasy.maintenance.service;

import com.stayeasy.maintenance.client.AccommodationClient;
import com.stayeasy.maintenance.dto.AccommodationDto;
import com.stayeasy.maintenance.dto.MaintenanceDetailsResponse;
import com.stayeasy.maintenance.dto.MaintenanceRequest;
import com.stayeasy.maintenance.dto.MaintenanceResponse;
import com.stayeasy.maintenance.dto.MaintenanceStatsResponse;
import com.stayeasy.maintenance.dto.MaintenanceUpdateRequest;
import com.stayeasy.maintenance.dto.RoomDto;
import com.stayeasy.maintenance.dto.RoomStatusRequest;
import com.stayeasy.maintenance.entity.Maintenance;
import com.stayeasy.maintenance.enums.MaintenancePriority;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import com.stayeasy.maintenance.exception.BadGatewayException;
import com.stayeasy.maintenance.exception.ConflictException;
import com.stayeasy.maintenance.exception.ResourceNotFoundException;
import com.stayeasy.maintenance.exception.ServiceUnavailableException;
import com.stayeasy.maintenance.mapper.MaintenanceMapper;
import com.stayeasy.maintenance.producer.MaintenanceProducer;
import com.stayeasy.maintenance.repository.MaintenanceRepository;
import feign.FeignException;
import feign.codec.DecodeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Logique métier des demandes de maintenance.
 *
 * Communication avec les autres microservices :
 *  - SCÉNARIO 1 (synchrone, OpenFeign) : Maintenance n'a aucune chambre à elle. Elle demande à
 *    Accommodation les hébergements et leurs chambres, l'utilisateur en choisit une. À la création, on demande à Accommodation si la chambre
 *    existe. Si elle n'existe pas -> demande refusée (404). Si Accommodation ne répond pas -> 503.
 *    Si sa réponse est illisible -> 502. GET /{id}/details renvoie la demande enrichie avec sa chambre.
 *  - SCÉNARIO 2 (asynchrone, RabbitMQ) : à la création et à la fin d'une intervention, on publie
 *    un événement sur l'exchange "stayeasy.events". Notification est abonné à "maintenance.completed" :
 *    il le consomme et prévient l'utilisateur. Chaque consommateur choisit les routing keys qui l'intéressent.
 */
@Service
public class MaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceService.class);

    /** Statuts de chambre définis par le microservice Accommodation. */
    private static final String ROOM_IN_MAINTENANCE = "EN_MAINTENANCE";
    private static final String ROOM_AVAILABLE = "DISPONIBLE";

    /** Statuts d'une demande encore ouverte (la chambre est alors en réparation). */
    private static final List<MaintenanceStatus> OPEN_STATUSES =
            List.of(MaintenanceStatus.PENDING, MaintenanceStatus.IN_PROGRESS);

    private final MaintenanceRepository repository;
    private final MaintenanceMapper mapper;
    private final AccommodationClient accommodationClient;
    private final MaintenanceProducer producer;

    public MaintenanceService(MaintenanceRepository repository, MaintenanceMapper mapper,
                              AccommodationClient accommodationClient, MaintenanceProducer producer) {
        this.repository = repository;
        this.mapper = mapper;
        this.accommodationClient = accommodationClient;
        this.producer = producer;
    }

    // =====================================================================
    //  LECTURE
    // =====================================================================

    /** Toutes les demandes, avec filtres optionnels par statut et/ou type. */
    public List<MaintenanceResponse> findAll(MaintenanceStatus status, MaintenanceType type) {
        List<Maintenance> list;
        if (status != null && type != null) {
            list = repository.findByStatusAndType(status, type);
        } else if (status != null) {
            list = repository.findByStatus(status);
        } else if (type != null) {
            list = repository.findByType(type);
        } else {
            list = repository.findAll();
        }
        return toResponses(list);
    }

    public MaintenanceResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
    }

    /**
     * Demande ENRICHIE : la demande vient de notre base, la chambre est demandée à Accommodation
     * par OpenFeign (même principe que la candidature enrichie de l'atelier 3).
     */
    public MaintenanceDetailsResponse findDetails(Long id) {
        Maintenance m = getEntity(id);
        RoomDto room = fetchRoom(m.getRoomId(),
                "La chambre " + m.getRoomId() + " de la demande #" + id + " n'existe plus chez Accommodation");
        return new MaintenanceDetailsResponse(mapper.toResponse(m), room);
    }

    public List<MaintenanceResponse> findByStatus(MaintenanceStatus status) {
        return toResponses(repository.findByStatus(status));
    }

    public List<MaintenanceResponse> findByType(MaintenanceType type) {
        return toResponses(repository.findByType(type));
    }

    /**
     * Chiffres clés pour le tableau de bord du frontend : nombre de demandes par statut,
     * par type et par priorité, chambres à resynchroniser, durée moyenne d'une intervention.
     */
    public MaintenanceStatsResponse getStats() {
        List<Maintenance> all = repository.findAll();

        // Durée moyenne (en minutes) entre le signalement et la fin, pour les demandes terminées
        OptionalDouble average = all.stream()
                .filter(m -> m.getCompletedAt() != null && m.getReportDate() != null)
                .mapToLong(m -> Duration.between(m.getReportDate(), m.getCompletedAt()).toMinutes())
                .average();

        return new MaintenanceStatsResponse(
                all.size(),
                countBy(all, MaintenanceStatus.values(), Maintenance::getStatus),
                countBy(all, MaintenanceType.values(), Maintenance::getType),
                countBy(all, MaintenancePriority.values(), Maintenance::getPriority),
                all.stream().filter(m -> Boolean.TRUE.equals(m.getRoomSyncPending())).count(),
                average.isPresent() ? Math.round(average.getAsDouble()) : null);
    }

    // =====================================================================
    //  CHOIX DE LA CHAMBRE  (scénario 1 : la liste vient d'Accommodation)
    // =====================================================================

    /** Hébergements d'Accommodation : première étape du choix de la chambre. */
    public List<AccommodationDto> getAccommodations() {
        return fetchList("hébergements", null, accommodationClient::getAccommodations);
    }

    /** Chambres existant réellement chez Accommodation, pour un hébergement ou toutes. */
    public List<RoomDto> getRooms(Long accommodationId) {
        return fetchList("chambres", accommodationId, () -> accommodationClient.getRooms(accommodationId));
    }

    // =====================================================================
    //  CRÉATION  (scénario 1 + scénario 2)
    // =====================================================================

    public MaintenanceResponse create(MaintenanceRequest request) {
        // 1) SCÉNARIO 1 - OpenFeign : la chambre existe-t-elle ? (sinon exception -> 404, 502 ou 503)
        fetchRoom(request.getRoomId(),
                "La chambre " + request.getRoomId() + " n'existe pas : demande de maintenance refusée");

        // 2) Enregistrement dans MySQL (statut PENDING, date de signalement automatique)
        Maintenance saved = repository.save(mapper.toEntity(request));
        log.info("Demande #{} enregistree (chambre {}, type {}, statut {})",
                saved.getId(), saved.getRoomId(), saved.getType(), saved.getStatus());

        // 3) La chambre passe "EN_MAINTENANCE" chez Accommodation (non bloquant)
        saved = syncRoomStatus(saved, ROOM_IN_MAINTENANCE);

        // 4) SCÉNARIO 2 - RabbitMQ : on publie "maintenance.created", sans attendre de réponse
        producer.publishCreated(saved, findOwnerId(saved.getRoomId()));

        return mapper.toResponse(saved);
    }

    // =====================================================================
    //  MODIFICATION / SUPPRESSION
    // =====================================================================

    public MaintenanceResponse update(Long id, MaintenanceUpdateRequest request) {
        Maintenance m = getEntity(id);
        ensureNotClosed(m);
        mapper.updateEntity(m, request);
        log.info("Demande #{} modifiee", id);
        return mapper.toResponse(repository.save(m));
    }

    public void delete(Long id) {
        Maintenance m = getEntity(id);
        repository.delete(m);
        log.info("Demande #{} supprimee", id);
        // Si l'intervention était encore active, la chambre redevient disponible
        // (sauf si une autre demande est encore ouverte sur la même chambre)
        if (!m.getStatus().isClosed() && !otherOpenRequestOnRoom(m)) {
            tryUpdateRoomStatus(m.getRoomId(), ROOM_AVAILABLE);
        }
    }

    // =====================================================================
    //  SUIVI : affectation, statut, fin d'intervention
    // =====================================================================

    public MaintenanceResponse assignTechnician(Long id, String technicianId) {
        Maintenance m = getEntity(id);
        ensureNotClosed(m);
        m.setAssignedTechnicianId(technicianId);
        log.info("Technicien {} affecte a la demande #{}", technicianId, id);
        Maintenance saved = repository.save(m);
        producer.publishAssigned(saved, findOwnerId(saved.getRoomId()));
        return mapper.toResponse(saved);
    }

    public MaintenanceResponse changeStatus(Long id, MaintenanceStatus newStatus) {
        // COMPLETED = cas particulier (date de fin + événement RabbitMQ) : on réutilise complete()
        if (newStatus == MaintenanceStatus.COMPLETED) {
            return complete(id);
        }
        Maintenance m = getEntity(id);
        checkTransition(m, newStatus);
        if (newStatus == MaintenanceStatus.IN_PROGRESS && m.getAssignedTechnicianId() == null) {
            throw new ConflictException("Affectez d'abord un technicien avant de démarrer l'intervention #" + id);
        }
        m.setStatus(newStatus);
        Maintenance saved = repository.save(m);
        log.info("Demande #{} : statut -> {}", id, newStatus);

        if (newStatus == MaintenanceStatus.CANCELLED) {
            saved = releaseRoom(saved);
        }
        return mapper.toResponse(saved);
    }

    public MaintenanceResponse complete(Long id) {
        Maintenance m = getEntity(id);
        checkTransition(m, MaintenanceStatus.COMPLETED);
        m.setStatus(MaintenanceStatus.COMPLETED);
        m.setCompletedAt(LocalDateTime.now());
        Maintenance saved = repository.save(m);
        log.info("Demande #{} terminee", id);

        // La chambre redevient disponible (non bloquant), si plus aucune demande n'est ouverte dessus
        saved = releaseRoom(saved);

        // SCÉNARIO 2 - RabbitMQ : on publie "maintenance.completed"
        producer.publishCompleted(saved, findOwnerId(saved.getRoomId()));

        return mapper.toResponse(saved);
    }

    // =====================================================================
    //  SCÉNARIO 1 - OpenFeign vers Accommodation
    // =====================================================================

    /**
     * Appel SYNCHRONE : on attend la réponse d'Accommodation avant de continuer.
     * Gestion des erreurs distantes, comme dans l'atelier 3 :
     *  - 200 -> la chambre existe, on continue
     *  - 404 (FeignException.NotFound) -> la chambre n'existe pas -> ResourceNotFoundException -> 404
     *  - JSON illisible pour RoomDto (DecodeException) -> BadGatewayException -> 502
     *  - service arrêté / absent d'Eureka / trop lent (RetryableException, autre FeignException)
     *    -> ServiceUnavailableException -> 503
     * DecodeException hérite de FeignException : elle doit être attrapée AVANT FeignException.
     */
    private RoomDto fetchRoom(Long roomId, String notFoundMessage) {
        try {
            RoomDto room = accommodationClient.getRoom(roomId);
            log.info("[Feign] Chambre {} trouvee chez Accommodation (numero {}, statut {})",
                    roomId, room.getNumber(), room.getStatus());
            return room;
        } catch (FeignException.NotFound e) {
            log.warn("[Feign] Chambre {} introuvable chez Accommodation", roomId);
            throw new ResourceNotFoundException(notFoundMessage);
        } catch (DecodeException e) {
            log.error("[Feign] Reponse d'Accommodation illisible pour la chambre {} : {}", roomId, e.getMessage());
            throw new BadGatewayException(
                    "Réponse illisible du service Accommodation pour la chambre " + roomId);
        } catch (FeignException e) {
            log.error("[Feign] Accommodation injoignable ({}) : {}", e.status(), e.getMessage());
            throw new ServiceUnavailableException(
                    "Le service Accommodation est indisponible : impossible de vérifier la chambre " + roomId
                            + ". Réessayez plus tard.");
        }
    }

    /** Liste demandée à Accommodation, avec la même gestion des erreurs que fetchRoom. */
    private <T> List<T> fetchList(String what, Long accommodationId, Supplier<List<T>> call) {
        try {
            List<T> list = call.get();
            log.info("[Feign] {} {} recus d'Accommodation", list.size(), what);
            return list;
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("L'hébergement " + accommodationId + " n'existe pas chez Accommodation");
        } catch (DecodeException e) {
            log.error("[Feign] Liste des {} illisible : {}", what, e.getMessage());
            throw new BadGatewayException("Réponse illisible du service Accommodation (" + what + ")");
        } catch (FeignException e) {
            log.error("[Feign] Accommodation injoignable ({}) : {}", e.status(), e.getMessage());
            throw new ServiceUnavailableException(
                    "Le service Accommodation est indisponible : impossible de charger les " + what + ". Réessayez plus tard.");
        }
    }

    /** Propriétaire de la chambre, à prévenir par Notification. NON bloquant : null si Accommodation ne répond pas. */
    private String findOwnerId(Long roomId) {
        try {
            Long accommodationId = accommodationClient.getRoom(roomId).getAccommodationId();
            return accommodationId == null ? null : accommodationClient.getAccommodation(accommodationId).getOwnerId();
        } catch (FeignException e) {
            log.warn("[Feign] Proprietaire de la chambre {} introuvable : {}", roomId, e.getMessage());
            return null;
        }
    }

    /**
     * Fin ou annulation d'une demande : la chambre redevient DISPONIBLE, sauf si une AUTRE demande
     * est encore ouverte sur la même chambre (elle reste alors EN_MAINTENANCE).
     */
    private Maintenance releaseRoom(Maintenance m) {
        if (otherOpenRequestOnRoom(m)) {
            log.info("Chambre {} laissee EN_MAINTENANCE : une autre demande est encore ouverte dessus", m.getRoomId());
            return m;
        }
        return syncRoomStatus(m, ROOM_AVAILABLE);
    }

    private boolean otherOpenRequestOnRoom(Maintenance m) {
        return repository.existsByRoomIdAndStatusInAndIdNot(m.getRoomId(), OPEN_STATUSES, m.getId());
    }

    /**
     * Met à jour le statut de la chambre chez Accommodation. NON bloquant :
     * si l'appel échoue, la demande reste valide et on note roomSyncPending = true.
     */
    private Maintenance syncRoomStatus(Maintenance m, String roomStatus) {
        boolean pending = !tryUpdateRoomStatus(m.getRoomId(), roomStatus);
        if (pending != Boolean.TRUE.equals(m.getRoomSyncPending())) {
            m.setRoomSyncPending(pending);
            return repository.save(m);
        }
        return m;
    }

    private boolean tryUpdateRoomStatus(Long roomId, String roomStatus) {
        try {
            accommodationClient.updateRoomStatus(roomId, new RoomStatusRequest(roomStatus));
            log.info("[Feign] Chambre {} -> statut {}", roomId, roomStatus);
            return true;
        } catch (FeignException e) {
            log.warn("[Feign] Impossible de passer la chambre {} en {} : {}", roomId, roomStatus, e.getMessage());
            return false;
        }
    }

    // =====================================================================
    //  OUTILS
    // =====================================================================

    private Maintenance getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Demande de maintenance introuvable : " + id));
    }

    private void checkTransition(Maintenance m, MaintenanceStatus target) {
        if (!m.getStatus().canMoveTo(target)) {
            throw new ConflictException("Passage impossible de " + m.getStatus() + " à " + target
                    + " pour la demande #" + m.getId());
        }
    }

    private void ensureNotClosed(Maintenance m) {
        if (m.getStatus().isClosed()) {
            throw new ConflictException("La demande #" + m.getId() + " est clôturée (" + m.getStatus()
                    + ") : elle ne peut plus être modifiée");
        }
    }

    private List<MaintenanceResponse> toResponses(List<Maintenance> list) {
        return list.stream().map(mapper::toResponse).toList();
    }

    /**
     * Compte les demandes pour chaque valeur d'un enum, dans l'ordre de l'enum.
     * Ex. countBy(liste, MaintenanceStatus.values(), Maintenance::getStatus)
     *     -> { "PENDING": 3, "IN_PROGRESS": 1, "COMPLETED": 5, "CANCELLED": 0 }
     */
    private static <E extends Enum<E>> Map<String, Long> countBy(List<Maintenance> list, E[] values,
                                                                 Function<Maintenance, E> field) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (E value : values) {
            counts.put(value.name(), 0L);
        }
        for (Maintenance m : list) {
            E value = field.apply(m);
            if (value != null) {
                counts.merge(value.name(), 1L, Long::sum);
            }
        }
        return counts;
    }
}
