/**
 * Modèles (types TypeScript) et libellés en français de la page Maintenance.
 * Les types reprennent exactement le JSON renvoyé par le microservice Maintenance
 * (MaintenanceResponse, MaintenanceStatsResponse, SystemStatusResponse...).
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

/** Chambre renvoyée par le microservice Accommodation (GET /api/rooms). */
export interface Room {
  id: number;
  number?: string;
  type?: string;
  capacity?: number;
  price?: number;
  status?: string;
  accommodationId?: number;
}

/** GET /api/maintenances/{id}/details : la demande + sa chambre (obtenue par OpenFeign). */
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

/** GET /api/maintenances/system */
export interface SystemStatus {
  servedBy: string;
  database: string;
  rabbitmq: string;
  eureka: { name: string; instances: string[] }[];
  checkedAt: string;
}

/** Notification enregistrée par le microservice Notification (GET /api/notifications?userId=...). */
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

/** Erreur HTTP simplifiée pour l'affichage. */
export interface ApiError {
  /** Code HTTP (0 = pas de réponse du tout : Gateway arrêtée). */
  status: number;
  message: string;
  /** true si l'erreur vient de la Gateway elle-même (ex. Maintenance absent d'Eureka). */
  fromGateway: boolean;
}

/** Une ligne du journal des appels HTTP (panneau « Journal »). */
export interface HttpCall {
  id: number;
  method: string;
  path: string;
  at: Date;
  status: number | null;
  ms: number | null;
}

// ---------------------------------------------------------------------------
//  Libellés et explications (tout ce qui s'affiche en français)
// ---------------------------------------------------------------------------

export const STATUS_ORDER: MaintenanceStatus[] = ['PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'];

export const STATUS_INFO: Record<MaintenanceStatus, { label: string; hint: string; tone: string }> = {
  PENDING: { label: 'En attente', hint: 'Signalée, personne n’intervient encore', tone: 'amber' },
  IN_PROGRESS: { label: 'En cours', hint: 'Un technicien est sur place', tone: 'violet' },
  COMPLETED: { label: 'Terminée', hint: 'Réparée : la chambre est de nouveau disponible', tone: 'turq' },
  CANCELLED: { label: 'Annulée', hint: 'Abandonnée : la chambre est libérée', tone: 'grey' },
};

/** Même règle que MaintenanceStatus.canMoveTo(...) côté Java. */
export function canMoveTo(from: MaintenanceStatus, to: MaintenanceStatus): boolean {
  switch (from) {
    case 'PENDING': return to === 'IN_PROGRESS' || to === 'CANCELLED';
    case 'IN_PROGRESS': return to === 'COMPLETED' || to === 'CANCELLED';
    default: return false;
  }
}

export const TYPE_ORDER: MaintenanceType[] = ['PLOMBERIE', 'ELECTRICITE', 'CLIMATISATION', 'CHAUFFAGE', 'SERRURERIE', 'AUTRE'];

export const TYPE_INFO: Record<MaintenanceType, { label: string; icon: string; example: string }> = {
  PLOMBERIE: { label: 'Plomberie', icon: 'drop', example: 'Fuite d’eau, WC bouché' },
  ELECTRICITE: { label: 'Électricité', icon: 'bolt', example: 'Prise, lumière, disjoncteur' },
  CLIMATISATION: { label: 'Climatisation', icon: 'snow', example: 'Climatiseur en panne' },
  CHAUFFAGE: { label: 'Chauffage', icon: 'flame', example: 'Radiateur, chauffe-eau' },
  SERRURERIE: { label: 'Serrurerie', icon: 'key', example: 'Serrure, clé, porte' },
  AUTRE: { label: 'Autre', icon: 'dots', example: 'Tout le reste' },
};

export const PRIORITY_ORDER: MaintenancePriority[] = ['LOW', 'MEDIUM', 'HIGH'];

export const PRIORITY_INFO: Record<MaintenancePriority, { label: string; hint: string }> = {
  LOW: { label: 'Basse', hint: 'Peut attendre' },
  MEDIUM: { label: 'Moyenne', hint: 'À traiter aujourd’hui' },
  HIGH: { label: 'Haute', hint: 'Urgent : client gêné' },
};

/** Exemples de techniciens (le backend accepte n'importe quel identifiant). */
export const TECHNICIANS = [
  { id: 'tech-01', name: 'Sami', job: 'Plombier' },
  { id: 'tech-02', name: 'Ines', job: 'Électricienne' },
  { id: 'tech-03', name: 'Yassine', job: 'Frigoriste' },
  { id: 'tech-04', name: 'Meriem', job: 'Polyvalente' },
];

/** Explication des codes HTTP que Maintenance peut renvoyer. */
export const HTTP_CODES: { code: number; label: string; when: string }[] = [
  { code: 200, label: 'OK', when: 'Lecture ou modification réussie.' },
  { code: 201, label: 'Créée', when: 'Nouvelle demande enregistrée (POST).' },
  { code: 204, label: 'Supprimée', when: 'Suppression réussie : pas de contenu à renvoyer.' },
  { code: 400, label: 'Données invalides', when: 'Champ obligatoire manquant (@Valid) ou valeur d’enum inconnue.' },
  { code: 404, label: 'Introuvable', when: 'Demande inexistante, ou chambre inexistante chez Accommodation (OpenFeign).' },
  { code: 409, label: 'Conflit', when: 'Règle du cycle de vie : ex. démarrer sans technicien, modifier une demande clôturée.' },
  { code: 502, label: 'Mauvaise passerelle', when: 'Accommodation a répondu, mais son JSON est illisible.' },
  { code: 503, label: 'Indisponible', when: 'Accommodation arrêté ou absent d’Eureka (ou Maintenance absent pour la Gateway).' },
];
