import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { Accommodation, AccommodationService, Room, RoomWrite } from './accommodation.service';
import { AuthService } from './auth.service';

interface RoomForm {
  id?: number;
  number: string;
  type: string;
  capacity: number | null;
  price: number | null;
  status: string;
  accommodationId: number | null;
}

@Component({
  selector: 'app-rooms',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <section class="panel">
      <div class="panel-head">
        <div>
          <h2>Chambres</h2>
          <p>Gérez les chambres rattachées aux hébergements et leur disponibilité pour les réservations.</p>
        </div>
        <div class="actions">
          <button class="secondary" type="button" (click)="load()" [disabled]="loading">
            {{ loading ? 'Chargement...' : 'Actualiser' }}
          </button>
          <button class="primary" type="button" *ngIf="canManage" (click)="startCreate()"
            [disabled]="loading || !accommodations.length">
            Nouvelle chambre
          </button>
        </div>
      </div>

      <p class="error" *ngIf="error" role="alert">{{ error }}</p>
      <p class="success" *ngIf="success" role="status">{{ success }}</p>
      <p class="access-hint" *ngIf="!canManage" role="status">
        <ng-container *ngIf="isTechnician">Consultation en lecture seule : cette page affiche l'état opérationnel des chambres.</ng-container>
        <ng-container *ngIf="!isTechnician && !auth.localPreviewMode">La gestion des chambres est réservée au rôle Propriétaire. Demandez à un administrateur d’attribuer ce rôle à votre compte.</ng-container>
        <ng-container *ngIf="auth.localPreviewMode">Connectez-vous avec un compte Propriétaire ou Équipe technique pour consulter les chambres.</ng-container>
      </p>
      <button class="primary login-button" *ngIf="requiresLogin" type="button" (click)="loginRequested.emit()">
        Se connecter
      </button>

      <form class="room-form" *ngIf="editing" #roomNgForm="ngForm" (ngSubmit)="save(roomNgForm)">
        <h3>{{ roomForm.id ? 'Modifier la chambre' : 'Ajouter une chambre' }}</h3>
        <div class="form-grid">
          <label>Numéro
            <input [(ngModel)]="roomForm.number" name="number" required maxlength="40">
          </label>
          <label>Type
            <select [(ngModel)]="roomForm.type" name="type" required>
              <option value="">Sélectionner</option>
              <option>Simple</option><option>Double</option><option>Suite</option>
              <option>Familiale</option><option>Studio</option>
            </select>
          </label>
          <label>Capacité
            <input type="number" min="1" step="1" [(ngModel)]="roomForm.capacity" name="capacity" required>
          </label>
          <label>Prix par nuit (DT)
            <input type="number" min="0.01" step="0.01" [(ngModel)]="roomForm.price" name="price" required>
          </label>
          <label>Hébergement
            <select [(ngModel)]="roomForm.accommodationId" name="accommodationId" required>
              <option [ngValue]="null">Sélectionner un hébergement</option>
              <option *ngFor="let accommodation of myAccommodations" [ngValue]="accommodation.id">
                {{ accommodation.name }} — {{ accommodation.city }}
              </option>
            </select>
          </label>
          <label>Statut
            <select [(ngModel)]="roomForm.status" name="status" required>
              <option value="DISPONIBLE">Disponible</option>
              <option value="OCCUPEE">Occupée</option>
              <option value="EN_MAINTENANCE">En maintenance</option>
              <option value="HORS_SERVICE">Hors service</option>
              <option value="PARTAGEE">Partagée</option>
            </select>
          </label>
        </div>
        <div class="form-actions">
          <p class="missing" role="alert" *ngIf="roomNgForm.submitted && missingFields(roomNgForm) as missing">À compléter : {{ missing }}</p>
          <button class="secondary" type="button" (click)="cancelEdit()">Annuler</button>
          <button class="primary" type="submit" [disabled]="saving">
            {{ saving ? 'Enregistrement...' : 'Enregistrer' }}
          </button>
        </div>
      </form>

      <div class="empty" *ngIf="loading">Chargement des chambres...</div>
      <div class="empty" *ngIf="!loading && !error && accommodations.length && !rooms.length">
        Aucune chambre n'est encore enregistrée.
      </div>
      <div class="empty" *ngIf="!loading && !error && !accommodations.length">
        Créez d'abord un hébergement avant d'ajouter une chambre.
      </div>

      <div class="table-wrap" *ngIf="!loading && rooms.length">
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Numéro</th><th>Type</th><th>Capacité</th><th>Prix/nuit</th>
              <th>Hébergement</th><th>Statut</th><th *ngIf="canManage">Actions</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let room of rooms">
              <td>{{ room.id }}</td>
              <td>{{ room.number }}</td>
              <td>{{ room.type }}</td>
              <td>{{ room.capacity }}</td>
              <td>{{ room.price | number:'1.0-2' }} DT</td>
              <td>{{ accommodationName(room.accommodationId) }}</td>
              <td><span class="status">{{ statusLabel(room.status) }}</span></td>
              <td *ngIf="canManage">
                <div class="row-actions" *ngIf="isMine(room)">
                  <button class="edit" type="button" (click)="startEdit(room)">Modifier</button>
                  <button class="delete" type="button" (click)="deleteRoom(room)"
                    [disabled]="deletingId === room.id">
                    {{ deletingId === room.id ? 'Suppression...' : 'Supprimer' }}
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: [`
    .actions, .row-actions, .form-actions { display: flex; align-items: center; gap: 8px; }
    .room-form { margin-bottom: 20px; padding: 20px; border: 1px solid var(--line); border-radius: 14px; background: #fcfaff; }
    .room-form h3 { margin: 0 0 16px; color: var(--violet); }
    .form-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
    .form-grid label { display: flex; min-width: 0; flex-direction: column; gap: 6px; color: var(--violet); font-size: 12px; font-weight: 700; }
    .form-grid input, .form-grid select { width: 100%; min-width: 0; border: 1px solid #dacbe3; border-radius: 9px; padding: 10px 12px; color: var(--ink); background: #fff; font: inherit; }
    .form-actions { justify-content: flex-end; margin-top: 16px; }
    form.ng-submitted .ng-invalid { border-color: #c93a5f; background: #fff5f7; }
    .missing { flex: 1; margin: 0; color: #a8264c; font-size: 13px; font-weight: 700; }
    .secondary { border: 1px solid #d8c9e1; border-radius: 10px; padding: 11px 16px; background: #fff; color: var(--violet); cursor: pointer; font: inherit; font-weight: 700; }
    .status { display: inline-block; padding: 5px 8px; border-radius: 20px; background: var(--turq-soft); color: #27787a; font-size: 11px; font-weight: 800; }
    .row-actions button { border: 0; border-radius: 8px; padding: 7px 9px; cursor: pointer; font-size: 12px; font-weight: 700; }
    .edit { background: var(--orchid-soft); color: var(--violet); }
    .delete { background: #fdecef; color: #a1264a; }
    .login-button { margin: 0 0 16px; }
    .error, .success, .access-hint { margin: 0 0 16px; padding: 12px 16px; border-radius: 12px; }
    .error { border: 1px solid #f7d2dc; background: #fff5f7; color: #a8264c; }
    .success { border: 1px solid #cce8d9; background: #f3fbf6; color: #27784e; }
    .access-hint { border: 1px solid #e6d9ef; background: #fbf7ff; color: var(--violet); }
    @media (max-width: 760px) { .form-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 560px) { .form-grid { grid-template-columns: 1fr; } .panel-head { align-items: flex-start; flex-direction: column; } .actions { flex-wrap: wrap; } }
  `]
})
export class RoomsComponent implements OnInit, OnChanges {
  @Input() refreshTrigger = 0;
  @Output() loginRequested = new EventEmitter<void>();

  rooms: Room[] = [];
  accommodations: Accommodation[] = [];
  roomForm = this.emptyRoom();
  loading = true;
  saving = false;
  editing = false;
  deletingId: number | null = null;
  error = '';
  success = '';
  requiresLogin = false;

  constructor(private api: AccommodationService, public auth: AuthService) {}

  get canManage(): boolean {
    return this.auth.hasRole('PROPRIETAIRE');
  }

  get myAccommodations(): Accommodation[] {
    return this.accommodations.filter(accommodation => accommodation.ownerId === this.auth.subject);
  }

  /** Seul le propriétaire du logement voit Modifier et Supprimer ; le service refuse aussi les autres. */
  isMine(room: Room): boolean {
    return this.myAccommodations.some(accommodation => accommodation.id === room.accommodationId);
  }

  get isTechnician(): boolean {
    return this.auth.hasRole('EQUIPE_TECHNIQUE');
  }

  ngOnInit(): void {
    this.load();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['refreshTrigger'] && !changes['refreshTrigger'].firstChange) this.load();
  }

  accommodationName(id: number): string {
    return this.accommodations.find(accommodation => accommodation.id === id)?.name ?? `Hébergement #${id}`;
  }

  statusLabel(status: string): string {
    const labels: Record<string, string> = {
      DISPONIBLE: 'Disponible',
      OCCUPEE: 'Occupée',
      EN_MAINTENANCE: 'En maintenance',
      HORS_SERVICE: 'Hors service',
      PARTAGEE: 'Partagée'
    };
    return labels[status] ?? status;
  }

  startCreate(): void {
    this.roomForm = this.emptyRoom();
    this.editing = true;
    this.error = '';
    this.success = '';
  }

  startEdit(room: Room): void {
    this.roomForm = { ...room };
    this.editing = true;
    this.error = '';
    this.success = '';
  }

  cancelEdit(): void {
    this.editing = false;
    this.roomForm = this.emptyRoom();
  }

  /** Noms des champs obligatoires vides ou incorrects, affichés à côté du bouton Enregistrer. */
  missingFields(form: NgForm): string {
    const labels: Record<string, string> = { number: 'Numéro', type: 'Type', capacity: 'Capacité', price: 'Prix par nuit',
      accommodationId: 'Hébergement', status: 'Statut' };
    return Object.keys(form.controls).filter(name => form.controls[name].invalid)
      .map(name => labels[name] ?? name).join(', ');
  }

  save(form: NgForm): void {
    const { capacity, price, accommodationId } = this.roomForm;
    if (form.invalid || capacity === null || capacity <= 0 ||
        price === null || price <= 0 || accommodationId === null) {
      form.control.markAllAsTouched();
      this.error = '';
      return;
    }

    const { id } = this.roomForm;
    const payload: RoomWrite = {
      number: this.roomForm.number.trim(),
      type: this.roomForm.type,
      capacity,
      price,
      status: this.roomForm.status,
      accommodationId
    };

    this.saving = true;
    this.error = '';
    this.success = '';
    const request = id
      ? this.api.updateRoom(id, payload)
      : this.api.createRoom(payload);
    request.subscribe({
      next: () => {
        this.saving = false;
        this.cancelEdit();
        this.load(id ? 'Chambre modifiée.' : 'Chambre créée.');
      },
      error: error => {
        this.saving = false;
        this.setError(error, 'Impossible d’enregistrer la chambre.');
      }
    });
  }

  deleteRoom(room: Room): void {
    if (room.id == null || !window.confirm(`Supprimer la chambre « ${room.number} » ?`)) return;
    this.deletingId = room.id;
    this.error = '';
    this.success = '';
    this.api.deleteRoom(room.id).subscribe({
      next: () => {
        this.deletingId = null;
        this.load('Chambre supprimée.');
      },
      error: error => {
        this.deletingId = null;
        this.setError(error, 'Impossible de supprimer la chambre.');
      }
    });
  }

  load(successMessage = ''): void {
    this.loading = true;
    this.error = '';
    this.success = '';
    this.requiresLogin = false;
    forkJoin({
      accommodations: this.api.getAccommodations(),
      rooms: this.api.getRooms()
    }).subscribe({
      next: result => {
        this.accommodations = result.accommodations;
        this.rooms = result.rooms;
        this.loading = false;
        this.success = successMessage;
      },
      error: error => {
        this.loading = false;
        this.setError(error, 'Impossible de charger les chambres et les hébergements.');
      }
    });
  }

  private emptyRoom(): RoomForm {
    return {
      number: '',
      type: '',
      capacity: null,
      price: null,
      status: 'DISPONIBLE',
      accommodationId: null
    };
  }

  private setError(error: { status?: number; error?: { message?: string } }, fallback: string): void {
    this.requiresLogin = error.status === 401;
    this.error = this.requiresLogin
      ? 'Connectez-vous pour charger ou modifier les chambres.'
      : error.status === 403
        ? error.error?.message ?? 'Cette action est réservée au rôle Propriétaire.'
        : error.error?.message ?? fallback;
    if (this.requiresLogin) this.loginRequested.emit();
  }
}
