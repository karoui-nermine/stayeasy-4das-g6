import { Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import {
  ApiError, AppNotification, HttpCall, Maintenance, MaintenanceDetails, MaintenanceForm,
  MaintenanceStats, MaintenanceStatus, Room, SystemStatus
} from './maintenance.models';

/**
 * Tous les appels HTTP de la page Maintenance.
 *
 * Règle d'architecture : le frontend n'appelle JAMAIS un microservice directement.
 * Tout passe par l'API Gateway (port 9000), qui choisit le bon service grâce à Eureka :
 *   /api/maintenances/**  -> lb://maintenance
 *   /api/rooms/**         -> lb://accommodation
 *   /api/notifications/** -> lb://notification
 *
 * Chaque appel est noté dans `calls` (affiché dans le panneau « Journal »).
 */
@Injectable({ providedIn: 'root' })
export class MaintenanceService {
  readonly gatewayUrl = 'http://localhost:9000';
  private readonly api = '/api/maintenances';

  /** Journal des derniers appels HTTP (le plus récent en premier). */
  calls: HttpCall[] = [];
  private nextCallId = 1;

  constructor(private http: HttpClient) {}

  // ---------- Microservice Maintenance (nos 12 endpoints) ----------
  list(): Promise<Maintenance[]> { return this.send('GET', this.api); }
  stats(): Promise<MaintenanceStats> { return this.send('GET', `${this.api}/stats`); }
  system(): Promise<SystemStatus> { return this.send('GET', `${this.api}/system`); }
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

  // ---------- Autres microservices (toujours via la Gateway) ----------
  /** Accommodation : liste des chambres (pour choisir la chambre dans le formulaire). */
  rooms(): Promise<Room[]> { return this.send('GET', '/api/rooms'); }
  room(id: number): Promise<Room> { return this.send('GET', `/api/rooms/${id}`); }
  /** Notification : messages reçus par un utilisateur (preuve du scénario RabbitMQ). */
  notifications(userId: string): Promise<AppNotification[]> {
    return this.send('GET', `/api/notifications?userId=${encodeURIComponent(userId)}`);
  }

  /** Construit l'URL complète vers la Gateway (affichée dans l'interface). */
  url(path: string): string { return this.gatewayUrl + path; }

  /**
   * Envoie la requête à la Gateway, mesure sa durée et l'ajoute au journal.
   * En cas d'erreur, on rejette une ApiError lisible (code + message du backend).
   */
  private async send<T>(method: string, path: string, body?: unknown): Promise<T> {
    const call: HttpCall = { id: this.nextCallId++, method, path, at: new Date(), status: null, ms: null };
    this.calls = [call, ...this.calls].slice(0, 40);
    const start = performance.now();
    try {
      const response = await firstValueFrom(
        this.http.request<T>(method, this.gatewayUrl + path, { body, observe: 'response' }));
      call.status = response.status;
      return response.body as T;
    } catch (e) {
      const error = toApiError(e);
      call.status = error.status;
      throw error;
    } finally {
      call.ms = Math.round(performance.now() - start);
      this.calls = [...this.calls];
    }
  }
}

/**
 * Transforme une erreur Angular en message clair.
 *  - status 0 : aucune réponse -> la Gateway (port 9000) n'est pas lancée
 *  - corps avec "message" : erreur de NOTRE GlobalExceptionHandler (Maintenance)
 *  - corps avec "requestId" : erreur produite par la Gateway (service cible introuvable)
 */
export function toApiError(e: unknown): ApiError {
  if (!(e instanceof HttpErrorResponse)) {
    return { status: -1, message: String(e), fromGateway: false };
  }
  if (e.status === 0) {
    return { status: 0, message: 'Aucune réponse : la Gateway (port 9000) est-elle lancée ?', fromGateway: true };
  }
  const body = e.error ?? {};
  if (body && typeof body === 'object' && 'requestId' in body) {
    return {
      status: e.status,
      message: `La Gateway n'a pas pu joindre le service (${e.status} ${body.error ?? ''}). Est-il inscrit dans Eureka ?`,
      fromGateway: true,
    };
  }
  const message = (body && typeof body === 'object' && body.message) ? body.message : e.message;
  return { status: e.status, message, fromGateway: false };
}
