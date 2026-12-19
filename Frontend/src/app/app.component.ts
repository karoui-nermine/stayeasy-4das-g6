import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { DashboardComponent, DashSection } from './dashboard.component';
import { LandingComponent } from './landing.component';
import { NotificationsComponent } from './notifications.component';
import { ReservationsComponent } from './reservation/reservations.component';

type Section = 'dashboard' | DashSection;

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [
    CommonModule,
    DashboardComponent,
    LandingComponent,
    NotificationsComponent,
    ReservationsComponent,
  ],
  template: `
    <app-landing *ngIf="ready && !auth.authenticated"></app-landing>
    <div class="layout" *ngIf="ready && auth.authenticated; else loading">
      <aside class="sidebar">
        <div class="brand-row"><div class="brand" role="img" aria-label="Logo StayEasy"></div>StayEasy</div>
        <p class="muted">Espace personnel</p>
        <button *ngFor="let item of menu" [class.active]="section === item.id" (click)="open(item.id)" [attr.title]="item.label">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path [attr.d]="item.icon"></path></svg>
          <span class="lbl">{{item.label}}</span>
          <span class="badge" *ngIf="item.id === 'notifications' && unread">{{unread}}</span>
        </button>
        <div class="user">
          <span class="avatar">{{(auth.username || '?').charAt(0)}}</span>
          <span><b>{{auth.username}}</b><small>{{auth.localPreviewMode ? 'Mode démo local' : auth.roleLabel}}</small></span>
          <button class="logout" (click)="auth.logout()" title="Déconnexion" aria-label="Déconnexion">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 17l5-5-5-5M15 12H4"></path></svg>
          </button>
        </div>
      </aside>
      <main>
        <header>
          <div><small>StayEasy <span>/</span> <b>{{title}}</b></small><h1>{{title}}</h1></div>
        </header>
        <p class="error" *ngIf="error" role="alert">{{error}}</p>

        <app-dashboard *ngIf="section === 'dashboard'"
          (navigate)="open($event)" (unreadChange)="unread = $event"></app-dashboard>
        <app-notifications *ngIf="section === 'notifications'"
          (unreadChange)="unread = $event"></app-notifications>
        <app-reservations *ngIf="section === 'reservations'"></app-reservations>

        <section class="panel" *ngIf="section !== 'dashboard' && section !== 'notifications' && section !== 'reservations'">
          <div class="panel-head">
            <div><h2>{{title}}</h2><p>Consultez les informations disponibles depuis les microservices StayEasy.</p></div>
            <button class="primary" (click)="load()" [disabled]="loading">Actualiser</button>
          </div>
          <div class="table-wrap" *ngIf="rows.length; else empty">
            <table>
              <thead><tr><th *ngFor="let col of columns">{{col}}</th></tr></thead>
              <tbody><tr *ngFor="let row of rows"><td *ngFor="let col of columns">{{display(row[col])}}</td></tr></tbody>
            </table>
          </div>
          <ng-template #empty><div class="empty">{{loading ? 'Chargement…' : 'Aucune donnée à afficher, ou service indisponible.'}}</div></ng-template>
        </section>
        <footer>StayEasy · Prenez le temps de vous ressourcer.</footer>
      </main>
    </div>
    <ng-template #loading><div class="loading" *ngIf="!ready">Connexion à StayEasy…</div></ng-template>
  `,
})
export class AppComponent {
  ready = false;
  loading = false;
  section: Section = 'dashboard';
  rows: Record<string, unknown>[] = [];
  error = '';
  unread = 0;

  readonly menu: { id: Section; label: string; icon: string }[] = [
    { id: 'dashboard', label: 'Tableau de bord', icon: 'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z' },
    { id: 'hebergements', label: 'Hébergements', icon: 'M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6' },
    { id: 'reservations', label: 'Réservations', icon: 'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4' },
    { id: 'factures', label: 'Factures', icon: 'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6M9 16h3' },
    { id: 'notifications', label: 'Notifications', icon: 'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0' },
    { id: 'colocation', label: 'Colocation', icon: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6' },
    { id: 'maintenance', label: 'Maintenance', icon: 'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z' },
  ];

  constructor(public auth: AuthService, private api: ApiService) {}

  async ngOnInit(): Promise<void> {
    try {
      await this.auth.init();
      this.ready = true;
    } catch {
      this.error = 'Connexion impossible. Vérifiez que Keycloak est démarré sur le port 8180.';
      this.ready = true;
    }
  }

  get title(): string {
    return this.menu.find(item => item.id === this.section)?.label ?? 'StayEasy';
  }

  get columns(): string[] {
    return this.rows.length ? Object.keys(this.rows[0]).slice(0, 6) : [];
  }

  display(value: unknown): string {
    if (value === null || value === undefined) return '—';
    return typeof value === 'object' ? JSON.stringify(value) : String(value);
  }

  open(section: Section): void {
    this.section = section;
    this.error = '';
    if (section !== 'dashboard' && section !== 'notifications' && section !== 'reservations') {
      void this.load();
    }
  }

  async load(): Promise<void> {
    const paths: Record<Exclude<Section, 'dashboard' | 'notifications' | 'reservations'>, string> = {
      hebergements: '/api/accommodations',
      factures: '/api/invoices',
      colocation: '/api/v1/shared-stays',
      maintenance: '/api/maintenances',
    };
    if (this.section === 'dashboard' || this.section === 'notifications' || this.section === 'reservations') return;

    this.loading = true;
    this.error = '';
    try {
      await this.auth.refresh();
      const result = await this.api.get<unknown>(paths[this.section]);
      const values = Array.isArray(result) ? result : result ? [result] : [];
      this.rows = values.filter((value): value is Record<string, unknown> =>
        typeof value === 'object' && value !== null && !Array.isArray(value));
    } catch {
      this.rows = [];
      this.error = 'Impossible de charger les données. Vérifiez la Gateway et le microservice concerné.';
    } finally {
      this.loading = false;
    }
  }
}
