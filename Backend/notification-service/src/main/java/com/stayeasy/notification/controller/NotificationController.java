package com.stayeasy.notification.controller;

import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.security.CurrentUser;
import com.stayeasy.notification.security.CurrentUserResolver;
import com.stayeasy.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService service;
    private final CurrentUserResolver currentUser;

    public NotificationController(NotificationService service, CurrentUserResolver currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    private CurrentUser user() {
        return currentUser.current().orElse(null);
    }

    @GetMapping
    @Operation(summary = "Lister ses notifications (utilisateur du jeton Keycloak ; sans jeton : filtre userId/recipientId optionnel)")
    public List<NotificationResponse> all(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String recipientId) {
        CurrentUser user = user();
        if (user != null && !user.isAdmin()) {
            return service.findForUser(user);
        }
        String targetId = (recipientId != null && !recipientId.isBlank()) ? recipientId : userId;
        return service.findAll(targetId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter une notification par son identifiant")
    public NotificationResponse one(@PathVariable Long id) {
        return service.findById(id, user());
    }

    @GetMapping("/recipient/{userId}")
    @Operation(summary = "Scénario OpenFeign : récupérer le destinataire depuis MS7 (User)")
    public UserRecipientDto recipient(@PathVariable String userId) {
        return service.fetchRecipient(userId);
    }

    @PostMapping("/send")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Scénario OpenFeign : consulter MS7 (email/préférences), enregistrer et envoyer")
    public NotificationResponse send(@Valid @RequestBody SendNotificationRequest request) {
        return service.sendWithUserLookup(request);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Marquer une notification comme lue")
    public NotificationResponse read(@PathVariable Long id) {
        return service.markAsRead(id, user());
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Relancer l'envoi d'une notification en échec ou en attente")
    public NotificationResponse retry(@PathVariable Long id) {
        return service.retry(id, user());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une notification (204 ; 403 si elle appartient à un autre utilisateur)")
    public void delete(@PathVariable Long id) {
        service.delete(id, user());
    }
}
