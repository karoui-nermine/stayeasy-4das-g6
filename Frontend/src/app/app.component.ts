import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';

type Section = 'dashboard'|'hebergements'|'chambres'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
interface Accommodation {
  id?: number;
  name: string;
  description: string;
  address: string;
  city: string;
  type: string;
  maxCapacity: number | null;
  pricePerNight: number | null;
  ownerId: string;
  status: string;
}
interface Room {
  id?: number;
  number: string;
  type: string;
  capacity: number | null;
  price: number | null;
  status: string;
  accommodationId: number | null;
}

@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule],
  template: `
  <div class="layout" *ngIf="ready; else loading">
    <aside class="sidebar">
      <div class="brand" role="img" aria-label="StayEasy">Stay<span>Easy</span></div>
      <p class="muted">ESPACE PERSONNEL</p>
      <button *ngFor="let item of menu" [class.active]="section===item.id" (click)="open(item.id)">{{item.label}}</button>
      <div class="user"><b>{{auth.username}}</b><small>Connecté via Keycloak</small><button class="logout" (click)="auth.logout()">Déconnexion</button></div>
    </aside>
    <main>
      <header><div><small>PLATEFORME DE SÉJOURS & BIEN-ÊTRE</small><h1>{{title}}</h1></div><span class="pill">StayEasy</span></header>
      <p class="error" *ngIf="error">{{error}}</p>
      <section class="stats" *ngIf="section==='dashboard'">
        <article class="stat"><small>Hébergements</small><strong>{{counts.accommodations}}</strong></article>
        <article class="stat"><small>Réservations</small><strong>{{counts.reservations}}</strong></article>
        <article class="stat"><small>Factures</small><strong>{{counts.invoices}}</strong></article>
        <article class="stat"><small>Notifications</small><strong>{{counts.notifications}}</strong></article>
      </section>
      <section class="panel">
        <div class="panel-head">
          <div><h2>{{title}}</h2><p>Consultez les informations disponibles depuis les microservices StayEasy.</p></div>
          <div class="actions">
            <button class="secondary" (click)="load()">Actualiser</button>
            <button class="primary" *ngIf="section==='hebergements'" (click)="startCreate()">Nouvel hébergement</button>
            <button class="primary" *ngIf="section==='chambres'" (click)="startCreateRoom()">Nouvelle chambre</button>
          </div>
        </div>

        <form class="accommodation-form" *ngIf="section==='hebergements' && editing" (ngSubmit)="saveAccommodation()">
          <h3>{{accommodationForm.id ? 'Modifier l’hébergement' : 'Ajouter un hébergement'}}</h3>
          <div class="form-grid">
            <label>Nom<input [(ngModel)]="accommodationForm.name" name="name" required></label>
            <label>Ville<input [(ngModel)]="accommodationForm.city" name="city" required></label>
            <label>Type
              <select [(ngModel)]="accommodationForm.type" name="type" required>
                <option value="">Sélectionner</option>
                <option>Appartement</option><option>Maison</option><option>Villa</option><option>Studio</option><option>Chambre</option>
              </select>
            </label>
            <label>Statut
              <select [(ngModel)]="accommodationForm.status" name="status" required>
                <option value="ACTIVE">Actif</option><option value="INACTIVE">Inactif</option>
              </select>
            </label>
            <label>Adresse<input [(ngModel)]="accommodationForm.address" name="address" required></label>
            <label>Capacité<input type="number" min="1" [(ngModel)]="accommodationForm.maxCapacity" name="maxCapacity" required></label>
            <label>Prix/nuit (€)<input type="number" min="0.01" step="0.01" [(ngModel)]="accommodationForm.pricePerNight" name="pricePerNight" required></label>
            <label>Propriétaire<input [(ngModel)]="accommodationForm.ownerId" name="ownerId" required></label>
            <label class="full">Description<textarea rows="3" [(ngModel)]="accommodationForm.description" name="description"></textarea></label>
          </div>
          <div class="form-actions">
            <button type="button" class="secondary" (click)="cancelEdit()">Annuler</button>
            <button type="submit" class="primary" [disabled]="saving">{{saving ? 'Enregistrement…' : 'Enregistrer'}}</button>
          </div>
        </form>

        <form class="accommodation-form" *ngIf="section==='chambres' && editingRoom" (ngSubmit)="saveRoom()">
          <h3>{{roomForm.id ? 'Modifier la chambre' : 'Ajouter une chambre'}}</h3>
          <div class="form-grid">
            <label>Numéro<input [(ngModel)]="roomForm.number" name="roomNumber" required></label>
            <label>Type
              <select [(ngModel)]="roomForm.type" name="roomType" required>
                <option value="">Sélectionner</option>
                <option>Simple</option><option>Double</option><option>Suite</option><option>Familiale</option><option>Studios</option>
              </select>
            </label>
            <label>Capacité<input type="number" min="1" [(ngModel)]="roomForm.capacity" name="roomCapacity" required></label>
            <label>Prix/nuit (€)<input type="number" min="0.01" step="0.01" [(ngModel)]="roomForm.price" name="roomPrice" required></label>
            <label>Hébergement
              <select [(ngModel)]="roomForm.accommodationId" name="roomAccommodation" required>
                <option [ngValue]="null">Sélectionner</option>
                <option *ngFor="let accommodation of accommodations" [ngValue]="accommodation.id">{{accommodation.name}} ({{accommodation.city}})</option>
              </select>
            </label>
            <label>Statut
              <select [(ngModel)]="roomForm.status" name="roomStatus" required>
                <option value="AVAILABLE">Disponible</option>
                <option value="OCCUPIED">Occupée</option>
                <option value="MAINTENANCE">Maintenance</option>
              </select>
            </label>
          </div>
          <div class="form-actions">
            <button type="button" class="secondary" (click)="cancelRoomEdit()">Annuler</button>
            <button type="submit" class="primary" [disabled]="savingRoom">{{savingRoom ? 'Enregistrement…' : 'Enregistrer'}}</button>
          </div>
        </form>

        <ng-container *ngIf="section==='hebergements'; else roomsTable">
          <div class="table-wrap" *ngIf="rows.length; else empty">
            <table>
              <thead><tr><th>ID</th><th>Nom</th><th>Ville</th><th>Type</th><th>Capacité</th><th>Prix/nuit</th><th>Statut</th><th>Actions</th></tr></thead>
              <tbody>
                <tr *ngFor="let row of rows">
                  <td>{{row.id}}</td><td>{{row.name}}</td><td>{{row.city}}</td><td>{{row.type}}</td>
                  <td>{{row.maxCapacity}}</td><td>{{display(row.pricePerNight)}} €</td><td><span class="status">{{row.status}}</span></td>
                  <td><div class="row-actions"><button class="edit" (click)="startEdit(row)">Modifier</button><button class="delete" (click)="deleteAccommodation(row)">Supprimer</button></div></td>
                </tr>
              </tbody>
            </table>
          </div>
        </ng-container>
        <ng-template #roomsTable>
          <ng-container *ngIf="section==='chambres'; else genericTable">
            <div class="table-wrap" *ngIf="rows.length; else empty">
              <table>
                <thead><tr><th>ID</th><th>Numéro</th><th>Type</th><th>Capacité</th><th>Prix/nuit</th><th>Hébergement</th><th>Statut</th><th>Actions</th></tr></thead>
                <tbody>
                  <tr *ngFor="let row of rows">
                    <td>{{row.id}}</td><td>{{row.number}}</td><td>{{row.type}}</td><td>{{row.capacity}}</td>
                    <td>{{display(row.price)}} €</td><td>{{accommodationName(row.accommodationId)}}</td>
                    <td><span class="status">{{roomStatusLabel(row.status)}}</span></td>
                    <td><div class="row-actions"><button class="edit" (click)="startEditRoom(row)">Modifier</button><button class="delete" (click)="deleteRoom(row)">Supprimer</button></div></td>
                  </tr>
                </tbody>
              </table>
            </div>
          </ng-container>
        </ng-template>
        <ng-template #genericTable>
          <div class="table-wrap" *ngIf="rows.length; else empty">
            <table><thead><tr><th *ngFor="let col of columns">{{col}}</th></tr></thead>
            <tbody><tr *ngFor="let row of rows"><td *ngFor="let col of keys">{{display(row[col])}}</td></tr></tbody></table>
          </div>
        </ng-template>
        <ng-template #empty><div class="empty">Aucune donnée à afficher pour cette rubrique, ou service indisponible.</div></ng-template>
      </section>
      <footer>StayEasy · Prenez le temps de vous ressourcer.</footer>
    </main>
  </div>
  <ng-template #loading><div class="loading">Connexion à StayEasy…</div></ng-template>`,
})
export class AppComponent {
  ready = false; section: Section = 'dashboard'; rows: any[] = []; error = '';
  counts = { accommodations: 0, reservations: 0, invoices: 0, notifications: 0 };
  editing = false;
  saving = false;
  editingRoom = false;
  savingRoom = false;
  accommodations: Accommodation[] = [];
  accommodationForm: Accommodation = this.emptyAccommodation();
  roomForm: Room = this.emptyRoom();
  menu: {id: Section; label: string}[] = [
    {id:'dashboard',label:'Tableau de bord'},{id:'hebergements',label:'Hébergements'},
    {id:'chambres',label:'Chambres'},
    {id:'reservations',label:'Réservations'},{id:'factures',label:'Factures'},
    {id:'notifications',label:'Notifications'},{id:'colocation',label:'Colocation'},
    {id:'maintenance',label:'Maintenance'}
  ];
  constructor(public auth: AuthService, private api: ApiService) {}
  async ngOnInit(): Promise<void> {
    try { await this.auth.init(); this.ready = true; await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que Keycloak est démarré sur le port 8180.'; this.ready = true; }
  }
  get title(): string { return this.menu.find(x => x.id === this.section)?.label ?? 'StayEasy'; }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void { this.section = section; this.editing = false; this.editingRoom = false; void this.load(); }
  private emptyAccommodation(): Accommodation {
    return {
      name: '', description: '', address: '', city: '', type: '',
      maxCapacity: null, pricePerNight: null, ownerId: '', status: 'ACTIVE'
    };
  }
  private emptyRoom(): Room {
    return { number: '', type: '', capacity: null, price: null, status: 'AVAILABLE', accommodationId: null };
  }
  startCreate(): void {
    this.accommodationForm = this.emptyAccommodation();
    this.accommodationForm.ownerId = this.auth.username;
    this.editing = true;
  }
  startEdit(row: Accommodation): void {
    this.accommodationForm = { ...row };
    this.editing = true;
  }
  cancelEdit(): void { this.editing = false; }
  async saveAccommodation(): Promise<void> {
    if (!this.accommodationForm.name || !this.accommodationForm.address || !this.accommodationForm.city ||
        !this.accommodationForm.type || !this.accommodationForm.ownerId ||
        this.accommodationForm.maxCapacity === null || this.accommodationForm.pricePerNight === null) {
      this.error = 'Veuillez renseigner tous les champs obligatoires.';
      return;
    }
    this.saving = true;
    this.error = '';
    try {
      await this.auth.refresh();
      if (this.accommodationForm.id) {
        await this.api.put<Accommodation>(`/api/accommodations/${this.accommodationForm.id}`, this.accommodationForm);
      } else {
        await this.api.post<Accommodation>('/api/accommodations', this.accommodationForm);
      }
      this.editing = false;
      await this.load();
    } catch (e) {
      this.error = 'Impossible d’enregistrer l’hébergement. Vérifiez vos droits PROPRIETAIRE.';
    } finally {
      this.saving = false;
    }
  }
  async deleteAccommodation(row: Accommodation): Promise<void> {
    if (!row.id || !confirm(`Supprimer l’hébergement "${row.name}" ?`)) return;
    this.error = '';
    try {
      await this.auth.refresh();
      await this.api.delete(`/api/accommodations/${row.id}`);
      await this.load();
    } catch (e) {
      this.error = 'Suppression impossible : vérifiez les réservations à venir ou vos droits PROPRIETAIRE.';
    }
  }
  startCreateRoom(): void {
    this.roomForm = this.emptyRoom();
    this.editingRoom = true;
  }
  startEditRoom(row: Room): void {
    this.roomForm = { ...row };
    this.editingRoom = true;
  }
  cancelRoomEdit(): void { this.editingRoom = false; }
  accommodationName(id: number | null): string {
    return this.accommodations.find(x => x.id === id)?.name ?? (id ? `#${id}` : '—');
  }
  roomStatusLabel(status: string): string {
    const labels: Record<string,string> = { AVAILABLE: 'Disponible', OCCUPIED: 'Occupée', MAINTENANCE: 'Maintenance' };
    return labels[status] ?? status;
  }
  async saveRoom(): Promise<void> {
    if (!this.roomForm.number || !this.roomForm.type || this.roomForm.capacity === null ||
        this.roomForm.price === null || this.roomForm.accommodationId === null) {
      this.error = 'Veuillez renseigner tous les champs obligatoires de la chambre.';
      return;
    }
    this.savingRoom = true;
    this.error = '';
    try {
      await this.auth.refresh();
      if (this.roomForm.id) {
        await this.api.put<Room>(`/api/rooms/${this.roomForm.id}`, this.roomForm);
      } else {
        await this.api.post<Room>('/api/rooms', this.roomForm);
      }
      this.editingRoom = false;
      await this.load();
    } catch (e) {
      this.error = 'Impossible d’enregistrer la chambre.';
    } finally {
      this.savingRoom = false;
    }
  }
  async deleteRoom(row: Room): Promise<void> {
    if (!row.id || !confirm(`Supprimer la chambre "${row.number}" ?`)) return;
    this.error = '';
    try {
      await this.auth.refresh();
      await this.api.delete(`/api/rooms/${row.id}`);
      await this.load();
    } catch (e) {
      this.error = 'Impossible de supprimer la chambre.';
    }
  }
  async load(): Promise<void> {
    this.error = ''; this.rows = [];
    const paths: Record<Section,string> = {
      dashboard:'/api/accommodations', hebergements:'/api/accommodations', chambres:'/api/rooms',
      reservations:'/api/reservations', factures:'/api/invoices',
      notifications:'/api/notifications', colocation:'/api/v1/shared-stays',
      maintenance:'/api/maintenances'
    };
    try {
      await this.auth.refresh();
      const accommodationResult = await this.api.get<Accommodation[]>('/api/accommodations');
      this.accommodations = Array.isArray(accommodationResult) ? accommodationResult : [];
      const result = await this.api.get<any>(paths[this.section]);
      this.rows = Array.isArray(result) ? result : (result ? [result] : []);
      if (this.section === 'dashboard') {
        this.counts.accommodations = this.rows.length;
        const [r,i,n] = await Promise.all([
          this.api.get<any[]>('/api/reservations'), this.api.get<any[]>('/api/invoices'),
          this.api.get<any[]>('/api/notifications')
        ]);
        this.counts.reservations = r.length; this.counts.invoices = i.length; this.counts.notifications = n.length;
      }
    } catch (e) { this.error = 'Impossible de charger les données. Vérifiez la Gateway et les microservices.'; }
  }
}