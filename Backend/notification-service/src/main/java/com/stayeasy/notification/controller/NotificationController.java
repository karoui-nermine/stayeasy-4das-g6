package com.stayeasy.notification.controller;

import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UpdateNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
import com.stayeasy.notification.security.CurrentUser;
import com.stayeasy.notification.security.CurrentUserResolver;
import com.stayeasy.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications", description = "Consulter, envoyer, corriger, marquer comme lues et supprimer les notifications")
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
    @ApiResponse(responseCode = "200", description = "Les plus récentes en premier")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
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
    @ApiResponse(responseCode = "200", description = "La notification")
    @ApiResponse(responseCode = "400", ref = "DonneesInvalides")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    public NotificationResponse one(@PathVariable Long id) {
        return service.findById(id, user());
    }

    @GetMapping("/recipient/{userId}")
    @Operation(summary = "Scénario OpenFeign : récupérer le destinataire depuis MS7 (User)")
    @ApiResponse(responseCode = "200", description = "E-mail et préférences lus dans User")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    @ApiResponse(responseCode = "503", ref = "ServiceArrete")
    public UserRecipientDto recipient(@PathVariable String userId) {
        return service.fetchRecipient(userId);
    }

    @PostMapping("/send")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Scénario OpenFeign : consulter MS7 (email/préférences), enregistrer et envoyer")
    @ApiResponse(responseCode = "201", description = "Notification enregistrée et envoyée")
    @ApiResponse(responseCode = "400", ref = "DonneesInvalides")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    @ApiResponse(responseCode = "409", ref = "Conflit")
    @ApiResponse(responseCode = "503", ref = "ServiceArrete")
    public NotificationResponse send(@Valid @RequestBody SendNotificationRequest request) {
        return service.sendWithUserLookup(request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Corriger le titre et le message (administrateur ; 409 si la notification est déjà lue)")
    @ApiResponse(responseCode = "200", description = "Notification corrigée")
    @ApiResponse(responseCode = "400", ref = "DonneesInvalides")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    @ApiResponse(responseCode = "409", ref = "Conflit")
    public NotificationResponse update(@PathVariable Long id, @Valid @RequestBody UpdateNotificationRequest request) {
        return service.update(id, request, user());
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Marquer une notification comme lue")
    @ApiResponse(responseCode = "200", description = "Notification lue")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    public NotificationResponse read(@PathVariable Long id) {
        return service.markAsRead(id, user());
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Relancer l'envoi d'une notification en échec ou en attente")
    @ApiResponse(responseCode = "200", description = "Envoi relancé : voir status et lastError")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    @ApiResponse(responseCode = "409", ref = "Conflit")
    public NotificationResponse retry(@PathVariable Long id) {
        return service.retry(id, user());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une notification (204 ; 403 si elle appartient à un autre utilisateur)")
    @ApiResponse(responseCode = "204", description = "Notification supprimée")
    @ApiResponse(responseCode = "401", ref = "SansJeton")
    @ApiResponse(responseCode = "403", ref = "Interdit")
    @ApiResponse(responseCode = "404", ref = "Introuvable")
    public void delete(@PathVariable Long id) {
        service.delete(id, user());
    }
}
