package com.stayeasy.maintenance.mapper;

import com.stayeasy.maintenance.dto.MaintenanceRequest;
import com.stayeasy.maintenance.dto.MaintenanceResponse;
import com.stayeasy.maintenance.dto.MaintenanceUpdateRequest;
import com.stayeasy.maintenance.entity.Maintenance;
import org.springframework.stereotype.Component;

/** Conversion entre l'entité (table MySQL) et les DTO (JSON). */
@Component
public class MaintenanceMapper {

    /** DTO de création -> nouvelle entité (statut PENDING par défaut). */
    public Maintenance toEntity(MaintenanceRequest r) {
        Maintenance m = new Maintenance();
        m.setTitle(r.getTitle());
        m.setDescription(r.getDescription());
        m.setType(r.getType());
        if (r.getPriority() != null) {
            m.setPriority(r.getPriority());
        }
        m.setRoomId(r.getRoomId());
        m.setReporterId(r.getReporterId());
        return m;
    }

    /** Recopie les champs modifiables dans une entité existante. */
    public void updateEntity(Maintenance m, MaintenanceUpdateRequest r) {
        m.setTitle(r.getTitle());
        m.setDescription(r.getDescription());
        m.setType(r.getType());
        if (r.getPriority() != null) {
            m.setPriority(r.getPriority());
        }
    }

    /** Entité -> DTO de réponse. */
    public MaintenanceResponse toResponse(Maintenance m) {
        MaintenanceResponse r = new MaintenanceResponse();
        r.setId(m.getId());
        r.setTitle(m.getTitle());
        r.setType(m.getType());
        r.setStatus(m.getStatus());
        r.setPriority(m.getPriority());
        r.setRoomId(m.getRoomId());
        r.setDescription(m.getDescription());
        r.setReporterId(m.getReporterId());
        r.setAssignedTechnicianId(m.getAssignedTechnicianId());
        r.setReportDate(m.getReportDate());
        r.setUpdatedAt(m.getUpdatedAt());
        r.setCompletedAt(m.getCompletedAt());
        r.setRoomSyncPending(m.getRoomSyncPending());
        return r;
    }
}
