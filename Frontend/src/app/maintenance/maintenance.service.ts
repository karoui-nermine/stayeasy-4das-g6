import { Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import {
  Accommodation, ApiError, AppNotification, Maintenance, MaintenanceDetails, MaintenanceForm,
  MaintenanceStats, MaintenanceStatus, Room, STATUS_INFO, Technician
} from './maintenance.models';

/**
 * Appels HTTP de la rubrique Maintenance.
 * Toutes les requêtes passent par l'API Gateway (port 9000) ; le jeton Keycloak
 * est ajouté automatiquement par auth.interceptor.ts.
 */
@Injectable({ providedIn: 'root' })
export class MaintenanceService {
  private readonly base = 'http://localhost:9000';
  private readonly api = '/api/maintenances';

  constructor(private http: HttpClient) {}

  // ---------- Demandes de maintenance ----------
  list(): Promise<Maintenance[]> { return this.send('GET', this.api); }
  stats(): Promise<MaintenanceStats> { return this.send('GET', `${this.api}/stats`); }
  details(id: number): Promise<MaintenanceDetails> { return this.send('GET', `${this.api}/${id}/details`); }
  create(form: MaintenanceForm): Promise<Maintenance> { return this.send('POST', this.api, form); }
  update(id: number, form: Partial<MaintenanceForm>): Promise<Maintenance> { return this.send('PUT', `${this.api}/${id}`, form); }
  remove(id: number): Promise<void> { return this.send('DELETE', `${this.api}/${id}`); }
  assign(id: number, technicianId: string): Promise<Maintenance> {
    return this.send('PATCH', `${this.api}/${id}/assign`, { technicianId });
  }
  changeStatus(id: number, status: MaintenanceStatus): Promise<Maintenance> {
    return this.send('PATCH', `${this.api}/${id}/status`, { status });
  }
  complete(id: number): Promise<Maintenance> { return this.send('PATCH', `${this.api}/${id}/complete`); }

  // ---------- Chambres et notifications ----------
  async technicians(): Promise<Technician[]> {
    const users = await this.send<{ id: string; nom?: string; prenom?: string }[]>('GET', '/api/users/technicians');
    return users.map(u => ({ id: String(u.id), name: [u.prenom, u.nom].filter(Boolean).join(' ') || `Compte n°${u.id}` }));
  }
  /** Maintenance demande ces deux listes à Accommodation (OpenFeign) : on ne choisit que des chambres qui existent. */
  accommodations(): Promise<Accommodation[]> { return this.send('GET', `${this.api}/accommodations`); }
  rooms(): Promise<Room[]> { return this.send('GET', `${this.api}/rooms`); }
  notifications(userId: string): Promise<AppNotification[]> {
    return this.send('GET', `/api/notifications?userId=${encodeURIComponent(userId)}`);
  }

  /** Envoie la requête ; en cas d'erreur, rejette une ApiError avec un message lisible. */
  private async send<T>(method: string, path: string, body?: unknown): Promise<T> {
    try {
      return await firstValueFrom(this.http.request<T>(method, this.base + path, { body }));
    } catch (e) {
      throw toApiError(e);
    }
  }
}

/** Transforme une erreur Angular en message clair pour l'utilisateur. */
export function toApiError(e: unknown): ApiError {
  if (!(e instanceof HttpErrorResponse)) return { status: -1, message: String(e) };
  if (e.status === 0) return { status: 0, message: 'Le serveur ne répond pas. Réessayez dans un instant.' };
  if (e.status === 401 || e.status === 403) {
    return { status: e.status, message: 'Accès refusé : reconnectez-vous avec un compte autorisé.' };
  }
  const body = e.error ?? {};
  if (body && typeof body === 'object' && body.message && !('requestId' in body)) {
    return { status: e.status, message: readable(body.message) };
  }
  return { status: e.status, message: 'Service momentanément indisponible. Réessayez dans un instant.' };
}

/** Remplace les codes de statut (« COMPLETED ») par leur libellé (« Terminée »). */
function readable(message: string): string {
  return message.replace(/\b(PENDING|IN_PROGRESS|COMPLETED|CANCELLED)\b/g,
    code => `« ${STATUS_INFO[code as MaintenanceStatus].label} »`);
}
