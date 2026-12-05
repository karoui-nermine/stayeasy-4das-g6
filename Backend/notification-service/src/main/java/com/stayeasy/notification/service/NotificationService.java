package com.stayeasy.notification.service;

import com.stayeasy.notification.client.UserClient;
import com.stayeasy.notification.controller.UserMockController;
import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.entity.NotificationStatus;
import com.stayeasy.notification.exception.ConflictException;
import com.stayeasy.notification.exception.ResourceNotFoundException;
import com.stayeasy.notification.exception.ServiceUnavailableException;
import com.stayeasy.notification.mapper.NotificationMapper;
import com.stayeasy.notification.repository.NotificationRepository;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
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

    public NotificationService(
            NotificationRepository repository,
            NotificationMapper mapper,
            UserClient userClient,
            EmailSender emailSender,
            @Value("${notification.user-mock.fallback:true}") boolean userMockFallback) {
        this.repository = repository;
        this.mapper = mapper;
        this.userClient = userClient;
        this.emailSender = emailSender;
        this.userMockFallback = userMockFallback;
    }

    public List<NotificationResponse> findAll(String recipientId) {
        List<Notification> list = (recipientId != null && !recipientId.isBlank())
                ? repository.findByRecipientIdOrderByCreatedAtDesc(recipientId)
                : repository.findAllByOrderByCreatedAtDesc();
        return list.stream().map(mapper::toResponse).toList();
    }

    public NotificationResponse findById(Long id) {
        return mapper.toResponse(getEntity(id));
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
        return mapper.toResponse(dispatch(n));
    }

    /** Scénario 2 (RabbitMQ) : déduplique, enregistre en PENDING puis passe à SENT (ou FAILED). */
    @Transactional
    public void handleEvent(String routingKey, Map<String, Object> payload) {
        if (payload == null) return;
        String recipientId = extractRecipientId(payload);
        if (recipientId == null || recipientId.isBlank()) {
            log.warn("Événement {} ignoré : aucun recipientId / userId dans le payload", routingKey);
            return;
        }

        String eventId = payload.get("eventId") != null ? String.valueOf(payload.get("eventId")) : null;
        UserRecipientDto recipient = resolveRecipient(recipientId, false);
        String email = payload.get("email") != null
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

        EventTemplate template = buildEventTemplate(routingKey, payload);

        Notification notification = new Notification();
        notification.setEventId(eventId);
        notification.setRecipientId(recipientId);
        notification.setRecipientEmail(email);
        notification.setSourceService(template.sourceService());
        notification.setType(template.type());
        notification.setTitle(template.title());
        notification.setMessage(template.message());
        notification.setChannel(channel);

        persistAndDispatch(notification);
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
            return null;
        }
    }

    private String extractRecipientId(Map<String, Object> payload) {
        for (String key : List.of("recipientId", "userId", "guestId")) {
            Object val = payload.get(key);
            if (val != null && !String.valueOf(val).isBlank()) {
                return String.valueOf(val);
            }
        }
        return null;
    }

    private EventTemplate buildEventTemplate(String routingKey, Map<String, Object> m) {
        return switch (routingKey) {
            case "reservation.confirmed" -> new EventTemplate(
                    "reservation-service", "RESERVATION", "Réservation confirmée",
                    "Votre réservation #" + m.get("reservationId") + " est confirmée.");
            case "reservation.cancelled" -> new EventTemplate(
                    "reservation-service", "RESERVATION", "Réservation annulée",
                    "Votre réservation #" + m.get("reservationId") + " a été annulée.");
            case "invoice.paid", "payment.completed" -> new EventTemplate(
                    "facturation-service", "PAYMENT", "Paiement reçu",
                    "Le paiement de la réservation #" + m.get("reservationId") + " a été accepté.");
            case "maintenance.completed" -> new EventTemplate(
                    "maintenance-service", "MAINTENANCE", "Intervention terminée",
                    "L'intervention sur la chambre " + m.get("roomId") + " est terminée.");
            case "colocation.joined" -> new EventTemplate(
                    "colocation-service", "COLOCATION", "Colocation rejointe",
                    "Vous avez rejoint le séjour « " + m.get("title") + " ».");
            case "user.registered" -> new EventTemplate(
                    "user-service", "SYSTEM", "Bienvenue sur StayEasy",
                    "Votre compte est prêt, bon séjour !");
            default -> new EventTemplate(
                    "stayeasy", "SYSTEM", "Notification",
                    "Événement " + routingKey);
        };
    }

    private Notification getEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification introuvable : " + id));
    }

    private record EventTemplate(String sourceService, String type, String title, String message) {
    }
}
