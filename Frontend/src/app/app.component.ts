import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';
import { ReservationsComponent } from './reservation/reservations.component';

type Section = 'dashboard'|'hebergements'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
interface DashboardRoom { id: number; number?: string; type?: string; capacity?: number; price?: number; status: string; accommodationId?: number; }
interface DashboardReservation { id: number; roomId: number; guestName?: string; checkIn: string; checkOut: string; status: string; }
interface DashboardInvoice { totalAmount?: number; paidAt?: string | null; status?: string; }
interface DashboardNotification { id: number; type?: string; title?: string; message?: string; status?: string; createdAt?: string; readAt?: string | null; }
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, ReservationsComponent],
  styleUrls: ['./app.component.scss'],
  template: `
    <div class="layout" *ngIf="ready; else loading">
      <aside class="sidebar">
        <div class="brand" role="img" aria-label="StayEasy">Stay<span>Easy</span></div>
        <p class="muted">ESPACE PERSONNEL</p>
        <button *ngFor="let item of menu" [class.active]="section===item.id" (click)="open(item.id)">{{item.label}}</button>
        <div class="user"><b>{{auth.username}}</b><small>Connecté via Keycloak</small><button class="logout" (click)="auth.logout()">Déconnexion</button></div>
      </aside>
      <main>
        <header *ngIf="section!=='reservations' && section!=='dashboard'"><div><small>PLATEFORME DE SÉJOURS & BIEN-ÊTRE</small><h1>{{title}}</h1></div><span class="pill">StayEasy</span></header>
        <p class="error" *ngIf="error">{{error}}</p>

        <app-reservations *ngIf="section==='reservations'" />

        <section class="dashboard" *ngIf="section==='dashboard'">
          <div class="dashboard-heading">
            <div>
              <small>PLATEFORME DE SÉJOURS &amp; BIEN-ÊTRE</small>
              <h1>Tableau de bord</h1>
            </div>
            <div class="dashboard-actions">
              <button type="button" class="dashboard-button dashboard-refresh" (click)="load()" [disabled]="dashboardLoading">
                <span aria-hidden="true">↻</span> Actualiser
              </button>
              <button type="button" class="dashboard-button dashboard-new" (click)="open('reservations')">
                <span aria-hidden="true">＋</span> Nouvelle réservation
              </button>
            </div>
          </div>

          <section class="welcome-banner">
            <div class="welcome-copy">
              <h2>Bienvenue sur StayEasy</h2>
              <p>Hôtels, résidences et colocations : gérez tous vos séjours au même endroit.</p>
              <button type="button" class="welcome-action" (click)="open('hebergements')">Découvrir les hébergements <span aria-hidden="true">→</span></button>
            </div>
            <div class="banner-dots" aria-hidden="true"><i></i><i></i><i class="selected"></i></div>
          </section>

          <section class="dashboard-stats" aria-label="Résumé StayEasy">
            <article class="dashboard-stat">
              <span class="dashboard-stat-icon" aria-hidden="true">🏨</span>
              <div><strong>{{counts.accommodations}}</strong><span>Hébergements</span></div>
            </article>
            <article class="dashboard-stat">
              <span class="dashboard-stat-icon" aria-hidden="true">🗓️</span>
              <div><strong>{{counts.reservations}}</strong><span>Réservations</span></div>
            </article>
            <article class="dashboard-stat">
              <span class="dashboard-stat-icon" aria-hidden="true">🧾</span>
              <div><strong>{{counts.invoices}}</strong><span>Factures</span></div>
            </article>
            <article class="dashboard-stat">
              <span class="dashboard-stat-icon notification-stat-icon" aria-hidden="true">🔔</span>
              <div><strong>{{counts.notifications}}</strong><span>Notifications</span></div>
            </article>
          </section>

          <section class="rooms-section">
            <div class="dashboard-section-heading">
              <div><h2>Chambres disponibles</h2><p>Une sélection des chambres proposées sur StayEasy.</p></div>
              <button type="button" class="text-action" (click)="open('hebergements')">Réserver <span aria-hidden="true">→</span></button>
            </div>
            <div class="rooms-grid" *ngIf="featuredRooms.length; else noRooms">
              <article class="room-card" *ngFor="let room of featuredRooms">
                <div class="room-cover">
                  <span class="room-heart" aria-hidden="true">♡</span>
                  <span class="room-type">{{roomStatus(room.status)}}</span>
                </div>
                <div class="room-card-body">
                  <h3>Chambre {{room.number || room.id}}<span *ngIf="room.type"> · {{room.type}}</span></h3>
                  <p>Logement #{{room.accommodationId}}</p>
                  <div class="room-card-footer">
                    <strong>{{room.price == null ? '—' : (room.price | number:'1.0-2')}} DT <small>/ nuit</small></strong>
                    <button type="button" class="room-reserve" (click)="open('reservations')">Réserver</button>
                  </div>
                </div>
              </article>
            </div>
            <ng-template #noRooms>
              <div class="dashboard-empty">{{dashboardIssues.includes('chambres') ? 'Le service des chambres est indisponible.' : 'Aucune chambre disponible pour le moment.'}}</div>
            </ng-template>
          </section>

          <div class="dashboard-two-column">
            <section class="dashboard-widget recent-bookings">
              <div class="widget-heading">
                <div><h2>Dernières réservations</h2><p>Les séjours les plus récents</p></div>
                <button type="button" class="text-action" (click)="open('reservations')">Tout voir <span aria-hidden="true">→</span></button>
              </div>
              <div class="booking-list" *ngIf="latestReservations.length; else noBookings">
                <article class="booking-row" *ngFor="let reservation of latestReservations">
                  <span class="booking-room-thumb" aria-hidden="true">🛏️</span>
                  <div class="booking-row-copy">
                    <strong>{{reservation.guestName || 'Client'}}</strong>
                    <span>Chambre {{reservation.roomId}} · {{formatDateRange(reservation.checkIn, reservation.checkOut)}}</span>
                  </div>
                  <span class="booking-status" [class.status-confirmed]="reservation.status === 'CONFIRMED'"
                    [class.status-pending]="reservation.status === 'PENDING'">{{reservationStatus(reservation.status)}}</span>
                </article>
              </div>
              <ng-template #noBookings><div class="dashboard-empty compact">{{dashboardIssues.includes('réservations') ? 'Les réservations ne sont pas disponibles.' : 'Aucune réservation récente.'}}</div></ng-template>
            </section>

            <section class="dashboard-widget notification-widget">
              <div class="widget-heading">
                <div class="notification-title"><span class="notification-bell" aria-hidden="true">🔔</span><h2>Notifications</h2>
                  <span class="notification-count">{{unreadNotificationCount}}</span>
                </div>
                <button type="button" class="text-action" (click)="open('notifications')">Tout voir <span aria-hidden="true">→</span></button>
              </div>
              <div class="notification-list" *ngIf="recentNotifications.length; else noNotifications">
                <article class="notification-row" *ngFor="let notification of recentNotifications">
                  <span class="notification-kind" aria-hidden="true">{{notificationIcon(notification.type)}}</span>
                  <div class="notification-copy">
                    <strong>{{notification.title || notification.message || 'Notification StayEasy'}}</strong>
                    <span>{{notification.title && notification.message ? notification.message : notificationTime(notification.createdAt)}}</span>
                  </div>
                  <span class="unread-dot" *ngIf="!notification.readAt" [attr.aria-label]="'Non lue'"></span>
                </article>
              </div>
              <ng-template #noNotifications><div class="dashboard-empty compact">{{dashboardIssues.includes('notifications') ? 'Le service de notifications est indisponible.' : 'Aucune notification pour le moment.'}}</div></ng-template>
            </section>
          </div>

          <div class="dashboard-analytics">
            <section class="dashboard-widget revenue-widget">
              <div class="widget-heading">
                <div><h2>Revenus mensuels</h2><p>Évolution sur les 6 derniers mois (DT)</p></div>
                <span class="growth-badge" *ngIf="revenueGrowth !== null">↗ {{revenueGrowth > 0 ? '+' : ''}}{{revenueGrowth}}%</span>
              </div>
              <div class="revenue-chart" *ngIf="invoices.length; else noRevenue">
                <div class="chart-column" *ngFor="let month of monthlyRevenue">
                  <div class="chart-bar-track"><div class="chart-bar" [style.height.%]="month.height"></div></div>
                  <span>{{month.label}}</span>
                </div>
              </div>
              <ng-template #noRevenue><div class="dashboard-empty compact">{{dashboardIssues.includes('factures') ? 'Les factures ne sont pas disponibles.' : 'Aucun revenu enregistré pour cette période.'}}</div></ng-template>
            </section>

            <section class="dashboard-widget occupancy-widget">
              <div class="widget-heading">
                <div><h2>Taux d’occupation</h2><p>Répartition des chambres</p></div>
              </div>
              <div class="occupancy-content" *ngIf="occupancy.total; else noOccupancy">
                <div class="occupancy-donut" [style.background]="occupancyGradient">
                  <div><strong>{{occupancyRate}}%</strong></div>
                </div>
                <ul class="occupancy-legend">
                  <li><i class="legend-occupied"></i>Occupées <span>{{occupancyPercent(occupancy.occupied)}}%</span></li>
                  <li><i class="legend-reserved"></i>Réservées <span>{{occupancyPercent(occupancy.reserved)}}%</span></li>
                  <li><i class="legend-free"></i>Libres <span>{{occupancyPercent(occupancy.available)}}%</span></li>
                </ul>
              </div>
              <ng-template #noOccupancy><div class="dashboard-empty compact">{{dashboardIssues.includes('chambres') ? 'Les données des chambres ne sont pas disponibles.' : 'Aucune donnée d’occupation à afficher.'}}</div></ng-template>
            </section>
          </div>
        </section>

        <section class="panel" *ngIf="section!=='reservations' && section!=='dashboard'">
          <div class="panel-head"><div><h2>{{title}}</h2><p>Consultez les informations disponibles depuis les microservices StayEasy.</p></div>
            <button class="primary" (click)="load()">Actualiser</button></div>
          <div class="table-wrap" *ngIf="rows.length; else empty">
            <table><thead><tr><th *ngFor="let col of columns">{{col}}</th></tr></thead>
              <tbody><tr *ngFor="let row of rows"><td *ngFor="let col of keys">{{display(row[col])}}</td></tr></tbody></table>
          </div>
          <ng-template #empty><div class="empty">Aucune donnée à afficher pour cette rubrique, ou service indisponible.</div></ng-template>
        </section>
        <footer>StayEasy · Prenez le temps de vous ressourcer.</footer>
      </main>
    </div>
    <ng-template #loading><div class="loading">Connexion à StayEasy…</div></ng-template>`,
})
export class AppComponent {
  ready = false; section: Section = 'dashboard'; rows: any[] = []; error = '';
  dashboardLoading = false;
  dashboardIssues: string[] = [];
  rooms: DashboardRoom[] = [];
  reservations: DashboardReservation[] = [];
  invoices: DashboardInvoice[] = [];
  notifications: DashboardNotification[] = [];
  accommodations: unknown[] = [];
  counts = { accommodations: 0, reservations: 0, invoices: 0, notifications: 0 };
  menu: {id: Section; label: string}[] = [
    {id:'dashboard',label:'Tableau de bord'},{id:'hebergements',label:'Hébergements'},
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
  get featuredRooms(): DashboardRoom[] { return this.rooms.filter(room => room.status === 'DISPONIBLE').slice(0, 4); }
  get latestReservations(): DashboardReservation[] {
    return [...this.reservations]
      .sort((a, b) => b.checkIn.localeCompare(a.checkIn))
      .slice(0, 4);
  }
  get recentNotifications(): DashboardNotification[] {
    return [...this.notifications]
      .sort((a, b) => (b.createdAt ?? '').localeCompare(a.createdAt ?? ''))
      .slice(0, 4);
  }
  get unreadNotificationCount(): number {
    return this.notifications.filter(notification => !notification.readAt && notification.status?.toUpperCase() !== 'READ').length;
  }
  get monthlyRevenue(): { label: string; total: number; height: number }[] {
    const now = new Date();
    const months = Array.from({ length: 6 }, (_, index) => {
      const month = new Date(now.getFullYear(), now.getMonth() - 5 + index, 1);
      const key = `${month.getFullYear()}-${String(month.getMonth() + 1).padStart(2, '0')}`;
      const total = this.invoices.reduce((sum, invoice) => {
        return invoice.paidAt?.slice(0, 7) === key ? sum + Number(invoice.totalAmount ?? 0) : sum;
      }, 0);
      return {
        label: month.toLocaleDateString('fr-FR', { month: 'short' }).replace('.', ''),
        total,
        height: 0
      };
    });
    const max = Math.max(...months.map(month => month.total), 0);
    return months.map(month => ({ ...month, height: max > 0 ? (month.total / max) * 100 : 0 }));
  }
  get revenueGrowth(): number | null {
    const months = this.monthlyRevenue;
    const previous = months[months.length - 2]?.total ?? 0;
    const current = months[months.length - 1]?.total ?? 0;
    return previous > 0 ? Math.round(((current - previous) / previous) * 100) : null;
  }
  get occupancy(): { occupied: number; reserved: number; available: number; total: number } {
    const today = new Date().toISOString().slice(0, 10);
    const occupiedIds = new Set(this.rooms.filter(room => room.status === 'OCCUPEE').map(room => room.id));
    const reservedIds = new Set(this.reservations
      .filter(reservation =>
        reservation.status !== 'CANCELLED' &&
        reservation.checkIn <= today &&
        reservation.checkOut > today
      )
      .map(reservation => reservation.roomId)
      .filter(roomId => !occupiedIds.has(roomId)));
    const occupied = occupiedIds.size;
    const reserved = reservedIds.size;
    const available = this.rooms.filter(room =>
      room.status === 'DISPONIBLE' && !reservedIds.has(room.id)
    ).length;
    return { occupied, reserved, available, total: occupied + reserved + available };
  }
  get occupancyRate(): number {
    const { occupied, reserved, total } = this.occupancy;
    return total ? Math.round(((occupied + reserved) / total) * 100) : 0;
  }
  get occupancyGradient(): string {
    const { occupied, reserved, total } = this.occupancy;
    if (!total) return 'var(--dash-orchid-soft)';
    const occupiedEnd = (occupied / total) * 100;
    const reservedEnd = ((occupied + reserved) / total) * 100;
    return `conic-gradient(var(--dash-violet) 0 ${occupiedEnd}%, var(--dash-turquoise) ${occupiedEnd}% ${reservedEnd}%, var(--dash-orchid-soft) ${reservedEnd}% 100%)`;
  }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void { this.section = section; void this.load(); }
  occupancyPercent(value: number): number {
    return this.occupancy.total ? Math.round((value / this.occupancy.total) * 100) : 0;
  }
  roomStatus(status: string): string {
    return status === 'DISPONIBLE' ? 'Disponible' : status === 'OCCUPEE' ? 'Occupée' : status.replaceAll('_', ' ').toLowerCase();
  }
  reservationStatus(status: string): string {
    return status === 'CONFIRMED' ? 'Confirmée' : status === 'PENDING' ? 'En attente' : 'Annulée';
  }
  notificationIcon(type?: string): string {
    const normalized = type?.toUpperCase() ?? '';
    if (normalized.includes('RESERVATION')) return '✅';
    if (normalized.includes('PAYMENT') || normalized.includes('INVOICE')) return '🧾';
    if (normalized.includes('MAINTENANCE')) return '🛠️';
    if (normalized.includes('COLOCATION')) return '👥';
    return '🔔';
  }
  formatDateRange(checkIn: string, checkOut: string): string {
    const format = (value: string) => {
      const date = new Date(`${value}T00:00:00Z`);
      return Number.isNaN(date.getTime())
        ? value
        : date.toLocaleDateString('fr-FR', { day: '2-digit', month: 'short', timeZone: 'UTC' }).replace('.', '');
    };
    return `${format(checkIn)}–${format(checkOut)}`;
  }
  notificationTime(value?: string): string {
    if (!value) return '';
    const timestamp = new Date(value).getTime();
    if (Number.isNaN(timestamp)) return '';
    const minutes = Math.max(0, Math.floor((Date.now() - timestamp) / 60_000));
    if (minutes < 1) return 'À l’instant';
    if (minutes < 60) return `Il y a ${minutes} min`;
    const hours = Math.floor(minutes / 60);
    if (hours < 24) return `Il y a ${hours} h`;
    const days = Math.floor(hours / 24);
    return days === 1 ? 'Hier' : `Il y a ${days} j`;
  }
  async load(): Promise<void> {
    this.error = ''; this.rows = [];
    // La rubrique Réservations est gérée par <app-reservations />
    if (this.section === 'reservations') { return; }
    if (this.section === 'dashboard') {
      try {
        await this.auth.refresh();
        await this.loadDashboardData();
      } catch (e) {
        this.dashboardLoading = false;
        this.error = 'Impossible de charger le tableau de bord. Vérifiez la connexion à Keycloak.';
      }
      return;
    }
    const paths: Record<Section,string> = {
      dashboard:'/api/hebergements', hebergements:'/api/hebergements',
      reservations:'/api/reservations', factures:'/api/invoices',
      notifications:'/api/notifications', colocation:'/api/v1/shared-stays',
      maintenance:'/api/interventions'
    };
    try {
      await this.auth.refresh();
      const result = await this.api.get<any>(paths[this.section]);
      this.rows = Array.isArray(result) ? result : (result ? [result] : []);
    } catch (e) { this.error = 'Impossible de charger les données. Vérifiez la Gateway et les microservices.'; }
  }

  private async loadDashboardData(): Promise<void> {
    this.dashboardLoading = true;
    const results = await Promise.allSettled([
      this.api.get<unknown>('/api/hebergements'),
      this.api.get<unknown>('/api/rooms'),
      this.api.get<unknown>('/api/reservations'),
      this.api.get<unknown>('/api/invoices'),
      this.api.get<unknown>('/api/notifications')
    ]);
    const failures: string[] = [];
    this.accommodations = this.readList(results[0], 'hébergements', failures);
    this.rooms = this.readList<DashboardRoom>(results[1], 'chambres', failures);
    this.reservations = this.readList<DashboardReservation>(results[2], 'réservations', failures);
    this.invoices = this.readList<DashboardInvoice>(results[3], 'factures', failures);
    this.notifications = this.readList<DashboardNotification>(results[4], 'notifications', failures);
    this.counts = {
      accommodations: this.accommodations.length,
      reservations: this.reservations.length,
      invoices: this.invoices.length,
      notifications: this.notifications.length
    };
    this.dashboardIssues = failures;
    this.error = failures.length ? `Données indisponibles pour : ${failures.join(', ')}.` : '';
    this.dashboardLoading = false;
  }

  private readList<T>(result: PromiseSettledResult<unknown>, label: string, failures: string[]): T[] {
    if (result.status === 'rejected') {
      failures.push(label);
      return [];
    }
    if (!Array.isArray(result.value)) {
      failures.push(label);
      return [];
    }
    return result.value as T[];
  }
}