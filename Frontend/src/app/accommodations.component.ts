import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { Accommodation, AccommodationService, Room } from './accommodation.service';
import { AuthService } from './auth.service';
import { destinationPhotoUrl } from './destination-photo';

@Component({
  selector: 'app-accommodations',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <section class="panel">
      <div class="panel-head">
        <div>
          <h2>Hébergements</h2>
          <p>Consultez les logements et les chambres disponibles pour vos réservations.</p>
        </div>
        <div class="actions">
          <button class="secondary" type="button" (click)="load()" [disabled]="loading">
            {{ loading ? 'Chargement...' : 'Actualiser' }}
          </button>
          <button class="primary" *ngIf="canManage" type="button" (click)="startCreate()">
            Nouvel hébergement
          </button>
        </div>
      </div>

      <p class="error" *ngIf="error" role="alert">{{ error }}</p>
      <p class="access-hint" *ngIf="!canManage" role="status">
        La création, la modification et la suppression sont réservées au rôle Propriétaire.
        <ng-container *ngIf="!localPreviewMode">Demandez à un administrateur d’attribuer ce rôle à votre compte.</ng-container>
        <ng-container *ngIf="localPreviewMode">Connectez-vous avec un compte Propriétaire pour gérer les hébergements.</ng-container>
      </p>
      <button class="primary login-button" *ngIf="requiresLogin" type="button" (click)="loginRequested.emit()">
        Se connecter
      </button>

      <form class="accommodation-form" *ngIf="editing" #accommodationNgForm="ngForm"
        (ngSubmit)="save(accommodationNgForm)">
        <h3>{{ accommodationForm.id ? 'Modifier l’hébergement' : 'Ajouter un hébergement' }}</h3>
        <div class="form-grid">
          <label>Nom
            <input [(ngModel)]="accommodationForm.name" name="name" required maxlength="120">
          </label>
          <label>Ville
            <input [(ngModel)]="accommodationForm.city" name="city" required>
          </label>
          <div class="photo-preview full">
            <img [src]="accommodationPhoto(accommodationForm.city)" [alt]="'Photo illustrative de ' + (accommodationForm.city || 'la Tunisie')">
            <span>Photo associée automatiquement à {{ accommodationForm.city || 'la Tunisie' }}</span>
          </div>
          <label>Type
            <select [(ngModel)]="accommodationForm.type" name="type" required>
              <option value="">Sélectionner</option>
              <option>Appartement</option><option>Maison</option><option>Villa</option>
              <option>Studio</option><option>Chambre</option>
            </select>
          </label>
          <label>Statut
            <select [(ngModel)]="accommodationForm.status" name="status" required>
              <option value="ACTIVE">Actif</option><option value="INACTIVE">Inactif</option>
            </select>
          </label>
          <label>Adresse
            <input [(ngModel)]="accommodationForm.address" name="address" required>
          </label>
          <label>Capacité maximale
            <input type="number" min="1" step="1" [(ngModel)]="accommodationForm.maxCapacity" name="maxCapacity" required>
          </label>
          <label>Prix par nuit (DT)
            <input type="number" min="0.01" step="0.01" [(ngModel)]="accommodationForm.pricePerNight" name="pricePerNight" required>
          </label>
          <label>Identifiant propriétaire
            <input [(ngModel)]="accommodationForm.ownerId" name="ownerId" required>
          </label>
          <label class="full">Description
            <textarea rows="3" [(ngModel)]="accommodationForm.description" name="description"></textarea>
          </label>
        </div>
        <div class="form-actions">
          <p class="missing" role="alert" *ngIf="accommodationNgForm.submitted && missingFields(accommodationNgForm) as missing">À compléter : {{ missing }}</p>
          <button class="secondary" type="button" (click)="cancelEdit()">Annuler</button>
          <button class="primary" type="submit" [disabled]="saving">
            {{ saving ? 'Enregistrement...' : 'Enregistrer' }}
          </button>
        </div>
      </form>

      <div class="empty" *ngIf="loading">Chargement des hébergements...</div>
      <div class="empty" *ngIf="!loading && !error && !accommodations.length">
        Aucun hébergement n'est encore enregistré.
      </div>

      <div class="list-tools" *ngIf="!loading && accommodations.length">
        <label>Rechercher
          <input [(ngModel)]="searchTerm" [ngModelOptions]="{standalone: true}"
            placeholder="Nom, ville, type ou adresse" aria-label="Rechercher un hébergement">
        </label>
        <label>Trier par
          <select [(ngModel)]="sortBy" [ngModelOptions]="{standalone: true}" aria-label="Trier les hébergements">
            <option value="name">Nom : A à Z</option>
            <option value="city">Ville : A à Z</option>
            <option value="price-low">Prix : croissant</option>
            <option value="price-high">Prix : décroissant</option>
          </select>
        </label>
      </div>
      <div class="empty" *ngIf="!loading && accommodations.length && !visibleAccommodations.length">
        Aucun hébergement ne correspond à la recherche.
      </div>

      <div class="table-wrap" *ngIf="!loading && visibleAccommodations.length">
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Photo</th><th>Nom</th><th>Ville</th><th>Type</th><th>Capacité</th>
              <th>Prix/nuit</th><th>Chambres</th><th>Statut</th><th *ngIf="canManage">Actions</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngFor="let accommodation of visibleAccommodations">
              <td>{{ accommodation.id }}</td>
              <td><img class="accommodation-photo" [src]="accommodationPhoto(accommodation.city)"
                [alt]="'Photo illustrative de ' + (accommodation.city || 'la Tunisie')" loading="lazy"></td>
              <td>{{ accommodation.name }}</td>
              <td>{{ accommodation.city || '—' }}</td>
              <td>{{ accommodation.type || '—' }}</td>
              <td>{{ accommodation.maxCapacity ?? '—' }}</td>
              <td>{{ accommodation.pricePerNight == null ? '—' : (accommodation.pricePerNight | number:'1.0-2') + ' DT' }}</td>
              <td>
                <ul class="room-summary" *ngIf="roomsFor(accommodation.id).length; else noRooms">
                  <li *ngFor="let room of roomsFor(accommodation.id)">
                    Chambre {{ room.number }} · {{ room.price | number:'1.0-2' }} DT/nuit
                  </li>
                </ul>
                <ng-template #noRooms>—</ng-template>
              </td>
              <td><span class="status">{{ accommodation.status || 'ACTIVE' }}</span></td>
              <td *ngIf="canManage">
                <div class="row-actions" *ngIf="isMine(accommodation)">
                  <button class="edit" type="button" (click)="startEdit(accommodation)">Modifier</button>
                  <button class="delete" type="button" (click)="deleteAccommodation(accommodation)">Supprimer</button>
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
    .list-tools { display:flex; flex-wrap:wrap; gap:12px; margin:0 0 16px; }
    .list-tools label { display:flex; min-width:200px; flex-direction:column; gap:5px; color:var(--violet); font-size:11px; font-weight:750; }
    .list-tools input,.list-tools select { min-height:40px; padding:8px 11px; border:1px solid #e1d5e8; border-radius:10px; background:#fff; color:var(--ink); font:inherit; font-size:13px; }
    .accommodation-form { margin-bottom: 20px; padding: 20px; border: 1px solid var(--line); border-radius: 14px; background: #fcfaff; }
    .accommodation-form h3 { margin: 0 0 16px; color: var(--violet); }
    .form-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; }
    .form-grid label { display: flex; min-width: 0; flex-direction: column; gap: 6px; color: var(--violet); font-size: 12px; font-weight: 700; }
    .form-grid input, .form-grid select, .form-grid textarea { width: 100%; min-width: 0; border: 1px solid #dacbe3; border-radius: 9px; padding: 10px 12px; color: var(--ink); background: #fff; font: inherit; }
    .form-grid .full { grid-column: 1 / -1; }
    form.ng-submitted .ng-invalid { border-color: #c93a5f; background: #fff5f7; }
    .missing { flex: 1; margin: 0; color: #a8264c; font-size: 13px; font-weight: 700; }
    .photo-preview { position: relative; display: flex; min-height: 120px; align-items: flex-end; overflow: hidden; border-radius: 12px; background: #eee5f2; }
    .photo-preview img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
    .photo-preview span { position: relative; z-index: 1; width: 100%; padding: 9px 12px; background: linear-gradient(transparent, #21152bd9); color: #fff; font-size: 12px; }
    .accommodation-photo { display: block; width: 76px; height: 56px; border-radius: 9px; object-fit: cover; }
    .form-actions { justify-content: flex-end; margin-top: 16px; }
    .secondary { border: 1px solid #d8c9e1; border-radius: 10px; padding: 11px 16px; background: #fff; color: var(--violet); cursor: pointer; font: inherit; font-weight: 700; }
    .status { display: inline-block; padding: 5px 8px; border-radius: 20px; background: var(--turq-soft); color: #27787a; font-size: 11px; font-weight: 800; }
    .row-actions button { border: 0; border-radius: 8px; padding: 7px 9px; cursor: pointer; font-size: 12px; font-weight: 700; }
    .edit { background: var(--orchid-soft); color: var(--violet); }
    .delete { background: #fdecef; color: #a1264a; }
    .room-summary { min-width: 135px; margin: 0; padding-left: 16px; color: var(--text-soft); font-size: 12px; }
    .room-summary li + li { margin-top: 4px; }
    .login-button { margin: 0 0 16px; }
    .error { margin: 0 0 16px; padding: 12px 16px; border: 1px solid #f7d2dc; border-radius: 12px; background: #fff5f7; color: #a8264c; }
    .access-hint { margin: 0 0 16px; padding: 12px 16px; border: 1px solid #e6d9ef; border-radius: 12px; background: #fbf7ff; color: var(--violet); }
    @media (max-width: 900px) { .form-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 560px) { .form-grid { grid-template-columns: 1fr; } .form-grid .full { grid-column: auto; } .panel-head { align-items: flex-start; flex-direction: column; } .actions { flex-wrap: wrap; } }
  `]
})
export class AccommodationsComponent implements OnInit, OnChanges {
  @Input() refreshTrigger = 0;
  @Input() searchQuery = '';
  @Output() loginRequested = new EventEmitter<void>();

  accommodations: Accommodation[] = [];
  rooms: Room[] = [];
  accommodationForm = this.emptyAccommodation();
  loading = true;
  saving = false;
  editing = false;
  error = '';
  requiresLogin = false;
  searchTerm = '';
  sortBy: 'name' | 'city' | 'price-low' | 'price-high' = 'name';

  constructor(private api: AccommodationService, private auth: AuthService) {}

  get canManage(): boolean {
    return this.auth.hasRole('PROPRIETAIRE');
  }

  /** Seul le propriétaire du logement voit Modifier et Supprimer ; le service refuse aussi les autres. */
  isMine(accommodation: Accommodation): boolean {
    return accommodation.ownerId === this.auth.subject;
  }

  get localPreviewMode(): boolean {
    return this.auth.localPreviewMode;
  }

  ngOnInit(): void {
    this.load();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['searchQuery']) this.searchTerm = this.searchQuery;
    if (changes['refreshTrigger'] && !changes['refreshTrigger'].firstChange) this.load();
  }

  get visibleAccommodations(): Accommodation[] {
    const query = this.searchTerm.trim().toLocaleLowerCase();
    return this.accommodations
      .filter(item => !query || [item.name, item.city, item.type, item.address]
        .some(value => value?.toLocaleLowerCase().includes(query)))
      .sort((a, b) => {
        switch (this.sortBy) {
          case 'city': return (a.city ?? '').localeCompare(b.city ?? '', 'fr', { sensitivity: 'base' });
          case 'price-low': return Number(a.pricePerNight ?? 0) - Number(b.pricePerNight ?? 0);
          case 'price-high': return Number(b.pricePerNight ?? 0) - Number(a.pricePerNight ?? 0);
          default: return (a.name ?? '').localeCompare(b.name ?? '', 'fr', { sensitivity: 'base' });
        }
      });
  }

  roomsFor(accommodationId?: number): Room[] {
    return this.rooms.filter(room => room.accommodationId === accommodationId);
  }

  accommodationPhoto(city?: string | null): string {
    return destinationPhotoUrl(city, 700);
  }

  startCreate(): void {
    this.accommodationForm = this.emptyAccommodation();
    this.accommodationForm.ownerId = this.auth.subject ?? '';
    this.editing = true;
    this.error = '';
  }

  startEdit(accommodation: Accommodation): void {
    this.accommodationForm = { ...accommodation };
    this.editing = true;
    this.error = '';
  }

  cancelEdit(): void {
    this.editing = false;
    this.accommodationForm = this.emptyAccommodation();
  }

  /** Noms des champs obligatoires vides ou incorrects, affichés à côté du bouton Enregistrer. */
  missingFields(form: NgForm): string {
    const labels: Record<string, string> = { name: 'Nom', city: 'Ville', type: 'Type', status: 'Statut', address: 'Adresse',
      maxCapacity: 'Capacité maximale', pricePerNight: 'Prix par nuit', ownerId: 'Identifiant propriétaire' };
    return Object.keys(form.controls).filter(name => form.controls[name].invalid)
      .map(name => labels[name] ?? name).join(', ');
  }

  save(form: NgForm): void {
    if (form.invalid || !this.accommodationForm.maxCapacity || !this.accommodationForm.pricePerNight) {
      form.control.markAllAsTouched();
      this.error = '';
      return;
    }

    this.saving = true;
    this.error = '';
    const { id, ...payload } = this.accommodationForm;
    const request = id
      ? this.api.updateAccommodation(id, payload)
      : this.api.createAccommodation(payload);
    request.subscribe({
      next: () => {
        this.saving = false;
        this.cancelEdit();
        this.load();
      },
      error: error => {
        this.saving = false;
        this.setError(error, 'Impossible d’enregistrer l’hébergement.');
      }
    });
  }

  deleteAccommodation(accommodation: Accommodation): void {
    if (!accommodation.id || !window.confirm(`Supprimer l’hébergement « ${accommodation.name} » ?`)) return;
    this.error = '';
    this.api.deleteAccommodation(accommodation.id).subscribe({
      next: () => this.load(),
      error: error => this.setError(error, 'Suppression impossible : vérifiez les réservations à venir et vos droits propriétaire.')
    });
  }

  load(): void {
    this.loading = true;
    this.error = '';
    this.requiresLogin = false;
    forkJoin({
      accommodations: this.api.getAccommodations(),
      rooms: this.api.getRooms()
    }).subscribe({
      next: result => {
        this.accommodations = result.accommodations;
        this.rooms = result.rooms;
        this.loading = false;
      },
      error: error => {
        this.loading = false;
        this.setError(error, 'Impossible de charger les hébergements. Vérifiez la Gateway et le service Accommodation.');
      }
    });
  }

  private emptyAccommodation(): Accommodation {
    return {
      name: '',
      description: '',
      address: '',
      city: '',
      type: '',
      maxCapacity: null,
      pricePerNight: null,
      ownerId: '',
      status: 'ACTIVE'
    };
  }

  private setError(error: { status?: number; error?: { message?: string } }, fallback: string): void {
    this.requiresLogin = error.status === 401;
    this.error = this.requiresLogin
      ? 'Connectez-vous pour charger ou modifier les hébergements.'
      : error.status === 403
        ? error.error?.message ?? 'Cette action est réservée au rôle Propriétaire.'
        : error.error?.message ?? fallback;
    if (this.requiresLogin) this.loginRequested.emit();
  }
}
