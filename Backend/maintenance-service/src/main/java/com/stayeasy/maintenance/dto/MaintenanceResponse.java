package com.stayeasy.maintenance.dto;

import com.stayeasy.maintenance.enums.MaintenancePriority;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import lombok.Data;

import java.time.LocalDateTime;

/** JSON renvoyé au client (Postman, frontend Angular). */
@Data
public class MaintenanceResponse {
    private Long id;
    private String title;
    private MaintenanceType type;
    private MaintenanceStatus status;
    private MaintenancePriority priority;
    private Long roomId;
    private String description;
    private String reporterId;
    private String assignedTechnicianId;
    private LocalDateTime reportDate;
    private LocalDateTime updatedAt;
    private LocalDateTime completedAt;
    private Boolean roomSyncPending;
}
