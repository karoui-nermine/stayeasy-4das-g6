package com.stayeasy.notification.controller;

import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.dto.SendNotificationRequest;
import com.stayeasy.notification.dto.UserRecipientDto;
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

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lister les notifications (optionnellement filtrées par destinataire)")
    public List<NotificationResponse> all(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String recipientId) {
        String targetId = (recipientId != null && !recipientId.isBlank()) ? recipientId : userId;
        return service.findAll(targetId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter une notification par son identifiant")
    public NotificationResponse one(@PathVariable Long id) {
        return service.findById(id);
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
        return service.markAsRead(id);
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Relancer l'envoi d'une notification en échec ou en attente")
    public NotificationResponse retry(@PathVariable Long id) {
        return service.retry(id);
    }
}
