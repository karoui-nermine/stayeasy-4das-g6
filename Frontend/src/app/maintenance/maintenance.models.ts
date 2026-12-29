/**
 * Modèles (types TypeScript) et libellés en français de la rubrique Maintenance.
 * Les types reprennent le JSON renvoyé par l'API (demandes, chambres, notifications).
 */

export type MaintenanceStatus = 'PENDING' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED';
export type MaintenanceType = 'PLOMBERIE' | 'ELECTRICITE' | 'CLIMATISATION' | 'CHAUFFAGE' | 'SERRURERIE' | 'AUTRE';
export type MaintenancePriority = 'LOW' | 'MEDIUM' | 'HIGH';

/** Une demande de maintenance (JSON de GET /api/maintenances). */
export interface Maintenance {
  id: number;
  title: string;
  description?: string | null;
  type: MaintenanceType;
  status: MaintenanceStatus;
  priority: MaintenancePriority;
  roomId: number;
  reporterId: string;
  assignedTechnicianId?: string | null;
  reportDate: string;
  updatedAt?: string | null;
  completedAt?: string | null;
  roomSyncPending?: boolean;
}

/** Corps de POST /api/maintenances (création) et PUT /api/maintenances/{id} (modification). */
export interface MaintenanceForm {
  title: string;
  description: string;
  type: MaintenanceType;
  priority: MaintenancePriority;
  roomId: number | null;
  reporterId: string;
}

/** Chambre de l'hôtel (GET /api/rooms). */
/** Hébergement (Accommodation) auquel appartiennent les chambres. */
export interface Accommodation { id: number; name: string; city?: string; ownerId?: string | null; }

export interface Room {
  id: number;
  number?: string;
  type?: string;
  capacity?: number;
  price?: number;
  status?: string;
  accommodationId?: number;
}

/** Une demande avec sa chambre. */
export interface MaintenanceDetails {
  maintenance: Maintenance;
  room: Room;
}

/** GET /api/maintenances/stats */
export interface MaintenanceStats {
  total: number;
  byStatus: Record<MaintenanceStatus, number>;
  byType: Record<MaintenanceType, number>;
  byPriority: Record<MaintenancePriority, number>;
  roomsToSync: number;
  averageResolutionMinutes: number | null;
}

/** Notification envoyée à un client. */
export interface AppNotification {
  id: number;
  userId: string;
  type?: string;
  title?: string;
  message?: string;
  channel?: string;
  status?: string;
  createdAt?: string;
  readAt?: string | null;
}

/** Erreur simplifiée pour l'affichage. */
export interface ApiError {
  /** Code HTTP (0 = pas de réponse du serveur). */
  status: number;
  message: string;
}


// ---------------------------------------------------------------------------
//  Libellés et explications (tout ce qui s'affiche en français)
// ---------------------------------------------------------------------------

export const STATUS_ORDER: MaintenanceStatus[] = ['PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'];

export const STATUS_INFO: Record<MaintenanceStatus, { label: string; hint: string; tone: string; icon: string }> = {
  PENDING: { label: 'En attente', hint: 'Signalée, personne n’intervient encore', tone: 'amber', icon: 'clock' },
  IN_PROGRESS: { label: 'En cours', hint: 'Un technicien est sur place', tone: 'violet', icon: 'wrench' },
  COMPLETED: { label: 'Terminée', hint: 'Réparée : la chambre est de nouveau disponible', tone: 'turq', icon: 'check' },
  CANCELLED: { label: 'Annulée', hint: 'Abandonnée : la chambre est libérée', tone: 'grey', icon: 'stop' },
};

/** Nom d'une photo d'illustration (src/assets/maintenance, crédits dans CREDITS.md).
 *  L'image est affichée par le SCSS : <span class="ph" [attr.data-photo]="nom">. */
export type PhotoName = 'hero' | 'signaler' | 'technicien' | 'notification' | 'plomberie' | 'electricite'
  | 'climatisation' | 'chauffage' | 'serrurerie' | 'autre';

/** Changements de statut autorisés (on avance toujours, jamais de retour en arrière). */
export function canMoveTo(from: MaintenanceStatus, to: MaintenanceStatus): boolean {
  switch (from) {
    case 'PENDING': return to === 'IN_PROGRESS' || to === 'CANCELLED';
    case 'IN_PROGRESS': return to === 'COMPLETED' || to === 'CANCELLED';
    default: return false;
  }
}

export const TYPE_ORDER: MaintenanceType[] = ['PLOMBERIE', 'ELECTRICITE', 'CLIMATISATION', 'CHAUFFAGE', 'SERRURERIE', 'AUTRE'];

export const TYPE_INFO: Record<MaintenanceType, { label: string; icon: string; example: string; photo: PhotoName }> = {
  PLOMBERIE: { label: 'Plomberie', icon: 'drop', example: 'Fuite d’eau, WC bouché', photo: 'plomberie' },
  ELECTRICITE: { label: 'Électricité', icon: 'bolt', example: 'Prise, lumière, disjoncteur', photo: 'electricite' },
  CLIMATISATION: { label: 'Climatisation', icon: 'snow', example: 'Climatiseur en panne', photo: 'climatisation' },
  CHAUFFAGE: { label: 'Chauffage', icon: 'flame', example: 'Radiateur, chauffe-eau', photo: 'chauffage' },
  SERRURERIE: { label: 'Serrurerie', icon: 'key', example: 'Serrure, clé, porte', photo: 'serrurerie' },
  AUTRE: { label: 'Autre', icon: 'dots', example: 'Tout le reste', photo: 'autre' },
};

export const PRIORITY_ORDER: MaintenancePriority[] = ['LOW', 'MEDIUM', 'HIGH'];

export const PRIORITY_INFO: Record<MaintenancePriority, { label: string; hint: string }> = {
  LOW: { label: 'Basse', hint: 'Peut attendre' },
  MEDIUM: { label: 'Moyenne', hint: 'À traiter aujourd’hui' },
  HIGH: { label: 'Haute', hint: 'Urgent : client gêné' },
};

/** Vrai compte « Équipe technique » (user-service) : c'est lui qui reçoit la notification d'affectation. */
export interface Technician { id: string; name: string; }
