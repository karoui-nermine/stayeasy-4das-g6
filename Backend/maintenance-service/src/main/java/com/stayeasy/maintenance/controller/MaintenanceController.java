package com.stayeasy.maintenance.controller;

import com.stayeasy.maintenance.dto.AssignmentRequest;
import com.stayeasy.maintenance.dto.MaintenanceRequest;
import com.stayeasy.maintenance.dto.MaintenanceResponse;
import com.stayeasy.maintenance.dto.MaintenanceUpdateRequest;
import com.stayeasy.maintenance.dto.StatusRequest;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import com.stayeasy.maintenance.service.MaintenanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Endpoints REST du microservice Maintenance.
 * Le Controller ne contient aucune règle métier : il reçoit la requête, appelle le Service,
 * et renvoie la réponse. Via la Gateway : http://localhost:8080/api/maintenances
 */
@RestController
@RequestMapping("/api/maintenances")
@Tag(name = "Maintenances", description = "Demandes de maintenance des chambres")
public class MaintenanceController {

    private final MaintenanceService service;

    public MaintenanceController(MaintenanceService service) {
        this.service = service;
    }

    @Operation(summary = "1. Créer une demande (vérifie la chambre via OpenFeign, publie maintenance.created)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceResponse create(@Valid @RequestBody MaintenanceRequest request) {
        return service.create(request);
    }

    @Operation(summary = "2. Lister les demandes (filtres optionnels ?status=... et ?type=...)")
    @GetMapping
    public List<MaintenanceResponse> findAll(@RequestParam(required = false) MaintenanceStatus status,
                                             @RequestParam(required = false) MaintenanceType type) {
        return service.findAll(status, type);
    }

    @Operation(summary = "3. Consulter une demande par ID")
    @GetMapping("/{id}")
    public MaintenanceResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @Operation(summary = "4. Modifier une demande (titre, description, type, priorité)")
    @PutMapping("/{id}")
    public MaintenanceResponse update(@PathVariable Long id, @Valid @RequestBody MaintenanceUpdateRequest request) {
        return service.update(id, request);
    }

    @Operation(summary = "5. Supprimer une demande")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @Operation(summary = "6. Changer le statut (PENDING -> IN_PROGRESS -> COMPLETED, ou CANCELLED)")
    @PatchMapping("/{id}/status")
    public MaintenanceResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return service.changeStatus(id, request.getStatus());
    }

    @Operation(summary = "7. Affecter un technicien")
    @PatchMapping("/{id}/assign")
    public MaintenanceResponse assign(@PathVariable Long id, @Valid @RequestBody AssignmentRequest request) {
        return service.assignTechnician(id, request.getTechnicianId());
    }

    @Operation(summary = "8a. Consulter les demandes par statut")
    @GetMapping("/status/{status}")
    public List<MaintenanceResponse> findByStatus(@PathVariable MaintenanceStatus status) {
        return service.findByStatus(status);
    }

    @Operation(summary = "8b. Consulter les demandes par type")
    @GetMapping("/type/{type}")
    public List<MaintenanceResponse> findByType(@PathVariable MaintenanceType type) {
        return service.findByType(type);
    }

    @Operation(summary = "9. Marquer l'intervention comme terminée (publie maintenance.completed)")
    @PatchMapping("/{id}/complete")
    public MaintenanceResponse complete(@PathVariable Long id) {
        return service.complete(id);
    }
}
