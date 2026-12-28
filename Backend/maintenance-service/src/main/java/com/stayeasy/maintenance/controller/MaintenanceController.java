package com.stayeasy.maintenance.controller;

import com.stayeasy.maintenance.dto.AccommodationDto;
import com.stayeasy.maintenance.dto.AssignmentRequest;
import com.stayeasy.maintenance.dto.MaintenanceDetailsResponse;
import com.stayeasy.maintenance.dto.MaintenanceRequest;
import com.stayeasy.maintenance.dto.MaintenanceResponse;
import com.stayeasy.maintenance.dto.MaintenanceStatsResponse;
import com.stayeasy.maintenance.dto.MaintenanceUpdateRequest;
import com.stayeasy.maintenance.dto.RoomDto;
import com.stayeasy.maintenance.dto.StatusRequest;
import com.stayeasy.maintenance.dto.SystemStatusResponse;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import com.stayeasy.maintenance.service.MaintenanceService;
import com.stayeasy.maintenance.service.SystemStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Endpoints REST du microservice Maintenance.
 * Le Controller ne contient aucune règle métier : il reçoit la requête, appelle le Service,
 * et renvoie la réponse. Via la Gateway : http://localhost:9000/api/maintenances
 * Documentation Swagger (atelier API Gateway, partie 4) : http://localhost:8083/swagger-ui.html
 */
@RestController
@RequestMapping("/api/maintenances")
@Tag(name = "Maintenances", description = "Demandes de maintenance des chambres")
public class MaintenanceController {

    private final MaintenanceService service;
    private final SystemStatusService systemStatusService;

    public MaintenanceController(MaintenanceService service, SystemStatusService systemStatusService) {
        this.service = service;
        this.systemStatusService = systemStatusService;
    }

    // Remarque : "/stats" et "/system" sont des chemins fixes. Spring les choisit avant "/{id}",
    // donc GET /api/maintenances/stats n'est pas pris pour la demande n° "stats".

    @Operation(summary = "0a. Chiffres clés pour le tableau de bord (par statut, type, priorité)")
    @ApiResponse(responseCode = "200", description = "Statistiques des demandes")
    @GetMapping("/stats")
    public MaintenanceStatsResponse stats() {
        return service.getStats();
    }

    @Operation(summary = "0b. État de l'architecture vu par Maintenance (instance, MySQL, RabbitMQ, services Eureka)")
    @ApiResponse(responseCode = "200", description = "État du système")
    @GetMapping("/system")
    public SystemStatusResponse system() {
        return systemStatusService.getStatus();
    }

    @Operation(summary = "0c. Hébergements où signaler un problème (lus chez Accommodation via OpenFeign)")
    @ApiResponse(responseCode = "200", description = "Hébergements d'Accommodation")
    @ApiResponse(responseCode = "503", description = "Accommodation indisponible")
    @GetMapping("/accommodations")
    public List<AccommodationDto> accommodations() {
        return service.getAccommodations();
    }

    @Operation(summary = "0d. Chambres à choisir, ?accommodationId=... facultatif (lues chez Accommodation via OpenFeign)")
    @ApiResponse(responseCode = "200", description = "Chambres d'Accommodation")
    @ApiResponse(responseCode = "404", description = "Hébergement introuvable chez Accommodation")
    @ApiResponse(responseCode = "503", description = "Accommodation indisponible")
    @GetMapping("/rooms")
    public List<RoomDto> rooms(@RequestParam(required = false) Long accommodationId) {
        return service.getRooms(accommodationId);
    }

    @Operation(summary = "1. Créer une demande (vérifie la chambre via OpenFeign, publie maintenance.created)")
    @ApiResponse(responseCode = "201", description = "Demande créée (statut PENDING)")
    @ApiResponse(responseCode = "400", description = "Données invalides")
    @ApiResponse(responseCode = "404", description = "Chambre introuvable chez Accommodation : demande refusée")
    @ApiResponse(responseCode = "502", description = "Réponse d'Accommodation illisible")
    @ApiResponse(responseCode = "503", description = "Accommodation indisponible")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceResponse create(@Valid @RequestBody MaintenanceRequest request) {
        return service.create(request);
    }

    @Operation(summary = "2. Lister les demandes (filtres optionnels ?status=... et ?type=...)")
    @ApiResponse(responseCode = "200", description = "Liste des demandes")
    @ApiResponse(responseCode = "400", description = "Statut ou type inconnu")
    @GetMapping
    public List<MaintenanceResponse> findAll(@RequestParam(required = false) MaintenanceStatus status,
                                             @RequestParam(required = false) MaintenanceType type) {
        return service.findAll(status, type);
    }

    @Operation(summary = "3. Consulter une demande par ID")
    @ApiResponse(responseCode = "200", description = "Demande trouvée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @GetMapping("/{id}")
    public MaintenanceResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @Operation(summary = "3b. Consulter une demande enrichie avec sa chambre (appel OpenFeign vers Accommodation)")
    @ApiResponse(responseCode = "200", description = "Demande + chambre")
    @ApiResponse(responseCode = "404", description = "Demande introuvable, ou chambre supprimée chez Accommodation")
    @ApiResponse(responseCode = "502", description = "Réponse d'Accommodation illisible")
    @ApiResponse(responseCode = "503", description = "Accommodation indisponible")
    @GetMapping("/{id}/details")
    public MaintenanceDetailsResponse findDetails(@PathVariable Long id) {
        return service.findDetails(id);
    }

    @Operation(summary = "4. Modifier une demande (titre, description, type, priorité)")
    @ApiResponse(responseCode = "200", description = "Demande modifiée")
    @ApiResponse(responseCode = "400", description = "Données invalides")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Demande clôturée : modification interdite")
    @PutMapping("/{id}")
    public MaintenanceResponse update(@PathVariable Long id, @Valid @RequestBody MaintenanceUpdateRequest request) {
        return service.update(id, request);
    }

    @Operation(summary = "5. Supprimer une demande")
    @ApiResponse(responseCode = "204", description = "Demande supprimée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @Operation(summary = "6. Changer le statut (PENDING -> IN_PROGRESS -> COMPLETED, ou CANCELLED)")
    @ApiResponse(responseCode = "200", description = "Statut modifié")
    @ApiResponse(responseCode = "400", description = "Statut inconnu")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Transition interdite (ex. IN_PROGRESS sans technicien)")
    @PatchMapping("/{id}/status")
    public MaintenanceResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return service.changeStatus(id, request.getStatus());
    }

    @Operation(summary = "7. Affecter un technicien")
    @ApiResponse(responseCode = "200", description = "Technicien affecté")
    @ApiResponse(responseCode = "400", description = "technicianId manquant")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Demande clôturée")
    @PatchMapping("/{id}/assign")
    public MaintenanceResponse assign(@PathVariable Long id, @Valid @RequestBody AssignmentRequest request) {
        return service.assignTechnician(id, request.getTechnicianId());
    }

    @Operation(summary = "8a. Consulter les demandes par statut")
    @ApiResponse(responseCode = "200", description = "Demandes ayant ce statut")
    @ApiResponse(responseCode = "400", description = "Statut inconnu")
    @GetMapping("/status/{status}")
    public List<MaintenanceResponse> findByStatus(@PathVariable MaintenanceStatus status) {
        return service.findByStatus(status);
    }

    @Operation(summary = "8b. Consulter les demandes par type")
    @ApiResponse(responseCode = "200", description = "Demandes de ce type")
    @ApiResponse(responseCode = "400", description = "Type inconnu")
    @GetMapping("/type/{type}")
    public List<MaintenanceResponse> findByType(@PathVariable MaintenanceType type) {
        return service.findByType(type);
    }

    @Operation(summary = "9. Marquer l'intervention comme terminée (publie maintenance.completed)")
    @ApiResponse(responseCode = "200", description = "Intervention terminée (statut COMPLETED)")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Seule une intervention IN_PROGRESS peut être terminée")
    @PatchMapping("/{id}/complete")
    public MaintenanceResponse complete(@PathVariable Long id) {
        return service.complete(id);
    }
}
