package com.stayeasy.notification.service;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.controller.UserMockController;
import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UpdateNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.entity.NotificationStatus;
import com.stayeasy.notification.exception.ConflictException;
import com.stayeasy.notification.exception.ForbiddenException;
import com.stayeasy.notification.exception.ResourceNotFoundException;
import com.stayeasy.notification.exception.ServiceUnavailableException;
import com.stayeasy.notification.mapper.NotificationMapper;
import com.stayeasy.notification.repository.NotificationRepository;
import com.stayeasy.notification.security.CurrentUser;
import io.micrometer.core.instrument.MeterRegistry;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final NotificationMapper mapper;
    private final UserClient userClient;
    private final EmailSender emailSender;
    private final boolean userMockFallback;
    private final MeterRegistry meters;

    public NotificationService(
            NotificationRepository repository,
            NotificationMapper mapper,
            UserClient userClient,
            EmailSender emailSender,
            @Value("${notification.user-mock.fallback:true}") boolean userMockFallback,
            MeterRegistry meters) {
        this.repository = repository;
        this.mapper = mapper;
        this.userClient = userClient;
        this.emailSender = emailSender;
        this.userMockFallback = userMockFallback;
        this.meters = meters;
    }

    public List<NotificationResponse> findAll(String recipientId) {
        List<Notification> list = (recipientId != null && !recipientId.isBlank())
                ? repository.findByRecipientIdOrderByCreatedAtDesc(recipientId)
                : repository.findAllByOrderByCreatedAtDesc();
        return list.stream().map(mapper::toResponse).toList();
    }

    /** « Lister ses notifications » : uniquement celles adressées à l'utilisateur connecté. */
    public List<NotificationResponse> findForUser(CurrentUser user) {
        return repository.findByRecipientIdInOrderByCreatedAtDesc(user.identifiers())
                .stream().map(mapper::toResponse).toList();
    }

    public NotificationResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
    }

    /** Lecture d'une notification avec contrôle d'accès (403 si elle appartient à un autre utilisateur). */
    public NotificationResponse findById(Long id, CurrentUser user) {
        return mapper.toResponse(getOwned(id, user));
    }

    @Transactional
    public NotificationResponse markAsRead(Long id, CurrentUser user) {
        getOwned(id, user);
        return markAsRead(id);
    }

    @Transactional
    public NotificationResponse retry(Long id, CurrentUser user) {
        getOwned(id, user);
        return retry(id);
    }

    /** Correction du texte par un administrateur, tant que le destinataire ne l'a pas lue. */
    @Transactional
    public NotificationResponse update(Long id, UpdateNotificationRequest request, CurrentUser user) {
        if (user != null && !user.isAdmin()) {
            throw new ForbiddenException("Seul un administrateur peut corriger une notification");
        }
        Notification n = getEntity(id);
        if (n.getReadAt() != null) {
            throw new ConflictException("Notification déjà lue : elle ne peut plus être corrigée");
        }
        n.setTitle(request.getTitle().trim());
        n.setMessage(request.getMessage().trim());
        return mapper.toResponse(repository.save(n));
    }

    /** Suppression définitive, réservée au destinataire (ou à l'administrateur). */
    @Transactional
    public void delete(Long id, CurrentUser user) {
        repository.delete(getOwned(id, user));
    }

    private Notification getOwned(Long id, CurrentUser user) {
        Notification n = getEntity(id);
        if (user != null && !user.isAdmin() && !user.owns(n.getRecipientId())) {
            throw new ForbiddenException("Cette notification ne vous est pas adressée");
        }
        return n;
    }

    /** Scénario 1 (OpenFeign) : récupère les coordonnées et préférences d'un utilisateur depuis MS7 (User). */
    public UserRecipientDto fetchRecipient(String recipientId) {
        return resolveRecipient(recipientId, true);
    }

    /** Scénario 1 (OpenFeign) : récupère le destinataire via MS7 puis enregistre et envoie la notification. */
    @Transactional
    public NotificationResponse sendWithUserLookup(SendNotificationRequest request) {
        UserRecipientDto recipient = resolveRecipient(request.getRecipientId(), true);
        String channel = (request.getChannel() != null && !request.getChannel().isBlank())
                ? request.getChannel().toUpperCase()
                : recipient.resolvePreferredChannel();

        if (request.getEventId() != null && !request.getEventId().isBlank()
                && repository.existsByEventIdAndRecipientIdAndChannel(
                        request.getEventId(), request.getRecipientId(), channel)) {
            throw new ConflictException("Notification déjà traitée pour cet événement");
        }

        Notification notification = new Notification();
        notification.setEventId(request.getEventId());
        notification.setRecipientId(request.getRecipientId());
        notification.setRecipientEmail(recipient.getEmail());
        notification.setSourceService("notification-api");
        notification.setType((request.getType() != null && !request.getType().isBlank())
                ? request.getType().toUpperCase() : "SYSTEM");
        notification.setTitle(request.getTitle());
        notification.setMessage("Bonjour " + recipient.resolveDisplayName() + ", " + request.getMessage());
        notification.setChannel(channel);

        return mapper.toResponse(persistAndDispatch(notification));
    }

    @Transactional
    public NotificationResponse markAsRead(Long id) {
        Notification n = getEntity(id);
        n.markAsRead();
        return mapper.toResponse(repository.save(n));
    }

    @Transactional
    public NotificationResponse retry(Long id) {
        Notification n = getEntity(id);
        if (n.getStatus() == NotificationStatus.SENT) {
            throw new ConflictException("Notification déjà envoyée");
        }
        // L'email a pu manquer au premier envoi (service User arrêté) : on le redemande avant de relancer
        if (n.getRecipientEmail() == null || n.getRecipientEmail().isBlank()) {
            UserRecipientDto recipient = resolveRecipient(n.getRecipientId(), false);
            if (recipient != null) {
                n.setRecipientEmail(recipient.getEmail());
            }
        }
        return mapper.toResponse(dispatch(n));
    }

    /**
     * Scénario 2 (RabbitMQ) : un événement peut produire plusieurs notifications, une par destinataire.
     * Chaque destinataire (client, propriétaire, technicien) reçoit un message adapté à son rôle ;
     * un rôle non concerné par l'événement ne reçoit rien. Déduplication par (eventId, destinataire, canal).
     */
    @Transactional
    public void handleEvent(String routingKey, Map<String, Object> payload) {
        if (payload == null) return;
        Map<String, List<String>> recipients = extractRecipients(payload);
        if (recipients.isEmpty()) {
            log.warn("Événement {} ignoré : aucun destinataire (userId, ownerId, technicianId) dans le payload", routingKey);
            return;
        }
        String eventId = payload.get("eventId") != null ? String.valueOf(payload.get("eventId")) : null;

        recipients.forEach((recipientId, roles) -> {
            // Une même personne peut avoir plusieurs rôles (ex. le propriétaire qui signale lui-même un
            // incident) : elle reçoit une seule notification, celle du premier rôle concerné.
            String role = roles.stream()
                    .filter(r -> buildEventTemplate(routingKey, r, payload) != null)
                    .findFirst().orElse(null);
            if (role == null) {
                log.debug("Événement {} : rien à envoyer aux rôles {}", routingKey, roles);
                return;
            }
            Map<String, Object> own = new HashMap<>(payload);
            if (payload.get("shares") instanceof Map<?, ?> shares) own.put("share", shares.get(recipientId));
            EventTemplate template = buildEventTemplate(routingKey, role, own);
            UserRecipientDto recipient = resolveRecipient(recipientId, false);
            String email = (ROLE_CLIENT.equals(role) && payload.get("email") != null)
                    ? String.valueOf(payload.get("email"))
                    : (recipient != null ? recipient.getEmail() : null);
            String channel = payload.get("channel") != null
                    ? String.valueOf(payload.get("channel")).toUpperCase()
                    : (recipient != null ? recipient.resolvePreferredChannel() : "EMAIL");

            if (eventId != null && !eventId.isBlank()
                    && repository.existsByEventIdAndRecipientIdAndChannel(eventId, recipientId, channel)) {
                log.info("Doublon ignoré : eventId={}, recipientId={}, channel={}", eventId, recipientId, channel);
                return;
            }

            Notification notification = new Notification();
            notification.setEventId(eventId);
            notification.setRecipientId(recipientId);
            notification.setRecipientRole(role);
            notification.setRecipientEmail(email);
            notification.setSourceService(template.sourceService());
            notification.setType(template.type());
            notification.setTitle(template.title());
            notification.setMessage(template.message());
            notification.setChannel(channel);
            persistAndDispatch(notification);
        });
    }

    private Notification persistAndDispatch(Notification notification) {
        notification.setStatus(NotificationStatus.PENDING);
        notification.setCreatedAt(LocalDateTime.now());
        Notification pending = repository.save(notification);
        return dispatch(pending);
    }

    private Notification dispatch(Notification notification) {
        SendResult result = emailSender.send(notification);
        if (result.success()) {
            notification.markAsSent();
        } else {
            notification.markAsFailed(result.errorMessage());
        }
        // Compteur lu par Prometheus et affiché dans Grafana
        meters.counter("stayeasy.notifications", "type", notification.getType(), "status", notification.getStatus().name()).increment();
        return repository.save(notification);
    }

    private UserRecipientDto resolveRecipient(String recipientId, boolean throwIfNotFound) {
        try {
            if (recipientId.chars().allMatch(Character::isDigit)) {
                return userClient.getUserProfile(Long.parseLong(recipientId));
            }
            return userClient.getByKeycloakId(recipientId);
        } catch (FeignException.NotFound e) {
            if (throwIfNotFound) {
                throw new ResourceNotFoundException("Utilisateur MS7 introuvable : " + recipientId);
            }
            return null;
        } catch (Exception e) {
            if (userMockFallback) {
                log.warn("MS7 (user-service) indisponible pour '{}' ({}) -> utilisation du mock temporaire",
                        recipientId, e.getClass().getSimpleName());
                Long numericId = recipientId.chars().allMatch(Character::isDigit)
                        ? Long.parseLong(recipientId) : 1L;
                return UserMockController.buildMock(recipientId, numericId);
            }
            if (throwIfNotFound) {
                throw new ServiceUnavailableException("Service User (MS7) indisponible");
            }
            log.warn("Email du destinataire {} introuvable : appel au service User (MS7) en échec ({})",
                    recipientId, e.getMessage());
            return null;
        }
    }

    public static final String ROLE_CLIENT = "CLIENT";
    public static final String ROLE_OWNER = "PROPRIETAIRE";
    public static final String ROLE_TECH = "TECHNICIEN";
    /** Séjour partagé : son créateur (qui peut être un voyageur) et les participants. */
    public static final String ROLE_ORGANIZER = "ORGANISATEUR";
    public static final String ROLE_MEMBER = "PARTICIPANT";

    /** Destinataires de l'événement et leurs rôles, dans l'ordre client → propriétaire → technicien → organisateur → participants. */
    private Map<String, List<String>> extractRecipients(Map<String, Object> payload) {
        Map<String, List<String>> recipients = new LinkedHashMap<>();
        addFirst(recipients, payload, ROLE_CLIENT, "recipientId", "userId", "guestId", "clientId", "reportedBy");
        addFirst(recipients, payload, ROLE_OWNER, "ownerId", "proprietaireId", "hostId");
        addFirst(recipients, payload, ROLE_TECH, "technicianId", "technicienId", "assigneeId");
        addFirst(recipients, payload, ROLE_ORGANIZER, "organizerId");
        if (payload.get("memberIds") instanceof List<?> members) {
            members.forEach(id -> recipients.computeIfAbsent(String.valueOf(id), key -> new ArrayList<>()).add(ROLE_MEMBER));
        }
        return recipients;
    }

    private void addFirst(Map<String, List<String>> into, Map<String, Object> payload, String role, String... keys) {
        for (String key : keys) {
            Object val = payload.get(key);
            if (val != null && !String.valueOf(val).isBlank()) {
                into.computeIfAbsent(String.valueOf(val), id -> new ArrayList<>()).add(role);
                return;
            }
        }
    }

    private static String v(Map<String, Object> m, String key) {
        Object val = m.get(key);
        return val == null ? "—" : String.valueOf(val);
    }

    /** Message adapté au rôle du destinataire, ou null si ce rôle n'est pas concerné par l'événement. */
    private EventTemplate buildEventTemplate(String routingKey, String role, Map<String, Object> m) {
        String res = v(m, "reservationId");
        String room = v(m, "roomId");
        String maint = v(m, "maintenanceId");
        if (routingKey.startsWith("colocation.")) return colocationTemplate(routingKey, role, m);
        return switch (routingKey) {
            case "reservation.requested" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("reservation-service", "RESERVATION", "Réservation enregistrée",
                        "Votre demande de réservation #" + res + " est enregistrée. Elle sera confirmée après le paiement.");
                case ROLE_OWNER -> new EventTemplate("reservation-service", "RESERVATION", "Nouvelle demande de réservation",
                        "Une demande de réservation #" + res + " a été faite pour la chambre " + room + ". Elle est en attente de paiement.");
                default -> null;
            };
            case "reservation.confirmed" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("reservation-service", "RESERVATION", "Réservation confirmée",
                        "Votre réservation #" + res + " est confirmée." + (m.containsKey("paymentId") && m.get("paymentId") == null
                                ? " Réglez la facture avant son échéance pour la conserver." : ""));
                case ROLE_OWNER -> new EventTemplate("reservation-service", "RESERVATION", "Nouvelle réservation",
                        "La réservation #" + res + " a été confirmée pour la chambre " + room + ". Préparez l'accueil du voyageur.");
                default -> null;
            };
            // Refus du propriétaire : seul le voyageur est prévenu, avec la raison
            case "reservation.cancelled" -> "REJECTED".equals(m.get("status")) ? (ROLE_CLIENT.equals(role)
                    ? new EventTemplate("reservation-service", "RESERVATION", "Demande de réservation refusée",
                            "Le propriétaire a refusé votre demande de réservation #" + res + ". Raison : " + v(m, "rejectionReason"))
                    : null) : switch (role) {
                case ROLE_CLIENT -> new EventTemplate("reservation-service", "RESERVATION", "Réservation annulée",
                        "Votre réservation #" + res + " a été annulée" + cancelCause(m) + ".");
                case ROLE_OWNER -> new EventTemplate("reservation-service", "RESERVATION",
                        cancelCause(m).isEmpty() ? "Réservation annulée par le voyageur" : "Réservation annulée",
                        "La réservation #" + res + " a été annulée" + cancelCause(m) + " : les dates de la chambre " + room + " sont de nouveau disponibles.");
                default -> null;
            };
            case "reservation.updated" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("reservation-service", "RESERVATION", "Dates modifiées",
                        "Votre réservation #" + res + " est maintenant " + dates(m) + ". Sa facture suit le nouveau prix.");
                case ROLE_OWNER -> new EventTemplate("reservation-service", "RESERVATION", "Dates de réservation modifiées",
                        "Le voyageur a changé les dates de la réservation #" + res + " (chambre " + room + ") : " + dates(m) + ".");
                default -> null;
            };
            case "invoice.created" -> ROLE_CLIENT.equals(role) ? new EventTemplate("facturation-service", "PAYMENT", "Facture à payer",
                    "Votre facture " + v(m, "invoiceNumber") + (m.get("totalAmount") != null ? " de " + m.get("totalAmount") + " " + v(m, "currency") : "")
                            + forReservation(m) + " est prête.") : null;
            case "invoice.failed" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("facturation-service", "PAYMENT", "Facture non payée",
                        "Votre facture " + v(m, "invoiceNumber") + forReservation(m) + " n'a pas été payée à temps : elle est annulée.");
                case ROLE_OWNER -> new EventTemplate("facturation-service", "PAYMENT", "Facture non payée",
                        "Le voyageur n'a pas payé la facture " + v(m, "invoiceNumber") + forReservation(m) + " à temps.");
                default -> null;
            };
            case "invoice.cancelled" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("facturation-service", "PAYMENT", "Facture annulée",
                        "Le propriétaire a annulé votre facture " + v(m, "invoiceNumber") + forReservation(m) + ".");
                case ROLE_OWNER -> new EventTemplate("facturation-service", "PAYMENT", "Facture annulée",
                        "La facture " + v(m, "invoiceNumber") + forReservation(m) + " est annulée.");
                default -> null;
            };
            case "invoice.paid", "payment.completed" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("facturation-service", "PAYMENT", "Paiement confirmé",
                        "Votre paiement pour la réservation #" + res + " a été accepté. Votre facture est disponible.");
                case ROLE_OWNER -> new EventTemplate("facturation-service", "PAYMENT", "Paiement encaissé",
                        "Le paiement de la réservation #" + res + (m.get("amount") != null ? " (" + m.get("amount") + " TND)" : "") + " a été reçu.");
                default -> null;
            };
            case "maintenance.created" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("maintenance-service", "MAINTENANCE", "Signalement enregistré",
                        "Votre signalement #" + maint + " pour la chambre " + room + " a été transmis à l'équipe technique.");
                case ROLE_OWNER -> new EventTemplate("maintenance-service", "MAINTENANCE", "Incident déclaré",
                        "Un incident" + (m.get("priority") != null ? " (priorité " + m.get("priority") + ")" : "") + " a été déclaré sur la chambre " + room + " (intervention #" + maint + ").");
                case ROLE_TECH -> new EventTemplate("maintenance-service", "MAINTENANCE", "Nouvel incident à traiter",
                        "Un incident est signalé sur la chambre " + room + " (intervention #" + maint + ").");
                default -> null;
            };
            case "maintenance.assigned" -> switch (role) {
                case ROLE_TECH -> new EventTemplate("maintenance-service", "MAINTENANCE", "Intervention assignée",
                        "L'intervention #" + maint + " sur la chambre " + room + " vous a été attribuée.");
                case ROLE_OWNER -> new EventTemplate("maintenance-service", "MAINTENANCE", "Technicien attribué",
                        "Un technicien a été attribué à l'intervention #" + maint + " (chambre " + room + ").");
                default -> null;
            };
            case "maintenance.completed" -> switch (role) {
                case ROLE_CLIENT -> new EventTemplate("maintenance-service", "MAINTENANCE", "Intervention terminée",
                        "L'intervention #" + maint + " sur la chambre " + room + " est terminée.");
                case ROLE_OWNER -> new EventTemplate("maintenance-service", "MAINTENANCE", "Chambre de nouveau disponible",
                        "L'intervention #" + maint + " est terminée : la chambre " + room + " est de nouveau disponible à la réservation.");
                case ROLE_TECH -> new EventTemplate("maintenance-service", "MAINTENANCE", "Intervention clôturée",
                        "La clôture de l'intervention #" + maint + " (chambre " + room + ") a bien été enregistrée.");
                default -> null;
            };
            case "accommodation.created" -> ROLE_OWNER.equals(role) ? new EventTemplate("accommodation-service", "ACCOMMODATION",
                    "Hébergement ajouté", "Votre hébergement « " + v(m, "name") + " » est enregistré. Ajoutez ses chambres pour recevoir des réservations.") : null;
            case "accommodation.updated" -> ROLE_OWNER.equals(role) ? new EventTemplate("accommodation-service", "ACCOMMODATION",
                    "Hébergement modifié", "Les informations de votre hébergement « " + v(m, "name") + " » ont été mises à jour.") : null;
            case "accommodation.deleted" -> ROLE_OWNER.equals(role) ? new EventTemplate("accommodation-service", "ACCOMMODATION",
                    "Hébergement supprimé", "Votre hébergement « " + v(m, "name") + " » et ses chambres ont été supprimés.") : null;
            case "room.created" -> ROLE_OWNER.equals(role) ? new EventTemplate("accommodation-service", "ACCOMMODATION",
                    "Chambre ajoutée", "La chambre " + v(m, "number") + " a été ajoutée à votre hébergement « " + v(m, "name") + " ».") : null;
            case "user.registered" -> ROLE_CLIENT.equals(role) ? new EventTemplate("user-service", "SYSTEM",
                    "Bienvenue sur StayEasy", "Votre compte est prêt, bon séjour !") : null;
            default -> ROLE_CLIENT.equals(role) ? new EventTemplate("stayeasy", "SYSTEM", "Notification",
                    "Événement " + routingKey) : null;
        };
    }

    private static String forReservation(Map<String, Object> m) {
        return m.get("reservationId") != null ? " pour la réservation #" + m.get("reservationId") : "";
    }

    private static String dates(Map<String, Object> m) {
        return "du " + day(m, "checkIn") + " au " + day(m, "checkOut");
    }

    private static String day(Map<String, Object> m, String key) {
        return m.get(key) == null ? "—" : LocalDate.parse(String.valueOf(m.get(key))).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    /** Vide quand c'est le voyageur qui a annulé. */
    private static String cancelCause(Map<String, Object> m) {
        return switch (String.valueOf(m.get("cancelReason"))) {
            case "PAYMENT_REFUSED" -> " car la facture n'a pas été payée";
            case "INVOICE_CANCELLED" -> " car sa facture a été annulée";
            case "DATES_UNAVAILABLE" -> " car les dates ne sont plus libres";
            default -> "";
        };
    }

    /** Séjours partagés : une phrase pour la personne concernée, une pour le créateur, une pour les participants. */
    private EventTemplate colocationTemplate(String routingKey, String role, Map<String, Object> m) {
        String stay = "« " + v(m, "title") + " »";
        String subject = "« " + v(m, "subject") + " »";
        String who = m.get("actorName") != null ? String.valueOf(m.get("actorName")) : "Un voyageur";
        String date = m.get("date") != null ? " (" + m.get("date") + ")" : "";
        String share = m.get("share") != null ? " Votre part est de " + m.get("share") + " TND, à rembourser au créateur du séjour." : "";
        String[] text = switch (routingKey.substring("colocation.".length())) {
            case "requested" -> texts("Demande de participation", "Votre demande pour rejoindre " + stay + " est envoyée.",
                    who + " demande à rejoindre votre séjour " + stay + ". Acceptez ou refusez sa demande.", null);
            case "request-cancelled" -> texts("Demande retirée", null, who + " ne demande plus à rejoindre votre séjour " + stay + ".", null);
            case "joined" -> ROLE_CLIENT.equals(role)
                    ? texts("Colocation rejointe", "Vous avez rejoint le séjour " + stay + ".", null, null)
                    : texts("Nouveau colocataire", null, who + " a rejoint votre séjour " + stay + ".", who + " a rejoint le séjour " + stay + ".");
            case "rejected" -> texts("Demande refusée", "Votre demande pour rejoindre " + stay + " a été refusée.", null, null);
            case "left" -> texts("Départ d'un participant", null, who + " a quitté votre séjour " + stay + ".", who + " a quitté le séjour " + stay + ".");
            case "updated" -> both("Séjour modifié", "Le séjour " + stay + " a été modifié : vérifiez ses dates et ses informations.");
            case "closed" -> both("Séjour clôturé", "Le séjour " + stay + " est clôturé : il n'accepte plus de nouveaux participants.");
            case "cancelled" -> both("Séjour annulé", "Le séjour " + stay + " est annulé.");
            case "activity-added" -> both("Nouvelle activité", "L'activité " + subject + date + " a été ajoutée au séjour " + stay + ".");
            case "activity-updated" -> both("Activité modifiée", "L'activité " + subject + date + " du séjour " + stay + " a été modifiée.");
            case "activity-deleted" -> both("Activité supprimée", "L'activité " + subject + " du séjour " + stay + " a été supprimée.");
            case "activity-joined" -> texts("Inscription à une activité", "Vous participez à l'activité " + subject + " du séjour " + stay + ".",
                    who + " participe à l'activité " + subject + " du séjour " + stay + ".", null);
            case "activity-left" -> texts("Désinscription d'une activité", null, who + " ne participe plus à l'activité " + subject + " du séjour " + stay + ".", null);
            case "vote-added" -> texts("Nouveau vote", null, "Votre vote " + subject + " est ouvert dans le séjour " + stay + ".",
                    "Un nouveau vote " + subject + " est ouvert dans le séjour " + stay + " : donnez votre avis.");
            case "vote-updated" -> both("Vote modifié", "Le vote " + subject + " du séjour " + stay + " a été modifié : vérifiez votre choix.");
            case "vote-closed" -> both("Vote terminé", "Le vote " + subject + " du séjour " + stay + " est terminé : les résultats sont disponibles.");
            case "vote-cancelled" -> both("Vote annulé", "Le vote " + subject + " du séjour " + stay + " a été annulé.");
            case "vote-cast" -> texts("Vote reçu", null, who + " a voté pour " + subject + " dans le séjour " + stay + ".", null);
            case "reservation-requested" -> both("Réservation du groupe", v(m, "subject") + " : la réservation est demandée pour le séjour " + stay + ".");
            case "reservation-confirmed" -> both("Réservation du groupe confirmée", v(m, "subject") + " : la réservation est confirmée pour le séjour " + stay + ".");
            case "reservation-cancelled" -> both("Réservation du groupe annulée", v(m, "subject") + " : la réservation du séjour " + stay + " n'est plus valable.");
            case "billing-paid" -> both("Facture du groupe payée", v(m, "subject") + " : la facture du séjour " + stay + " est payée." + share);
            default -> null;
        };
        if (text == null) return null;
        String message = switch (role) {
            case ROLE_CLIENT -> text[1];
            case ROLE_OWNER, ROLE_ORGANIZER -> text[2];
            case ROLE_MEMBER -> text[3];
            default -> null;
        };
        return message == null ? null : new EventTemplate("colocation-service", "COLOCATION", text[0], message);
    }

    private static String[] texts(String title, String person, String organizer, String member) {
        return new String[]{title, person, organizer, member};
    }

    private static String[] both(String title, String message) {
        return texts(title, null, message, message);
    }

    private Notification getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification introuvable : " + id));
    }

    private record EventTemplate(String sourceService, String type, String title, String message) {
    }
}
