import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { AuthDialogComponent, AuthMode } from './auth-dialog.component';
import { DashboardComponent, DashSection } from './dashboard.component';
import { LandingComponent } from './landing.component';
import { NotificationsComponent } from './notifications.component';
import { ReservationsComponent } from './reservation/reservations.component';
import { UserProfile, UserProfileComponent } from './user-profile.component';

type Section = 'dashboard' | 'profile' | DashSection;
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [
    CommonModule,
    AuthDialogComponent,
    DashboardComponent,
    LandingComponent,
    NotificationsComponent,
    ReservationsComponent,
    UserProfileComponent,
  ],
  template: `
    <app-landing *ngIf="ready && !auth.authenticated"
      (loginRequested)="showAuth('login')" (registerRequested)="showAuth('register')"></app-landing>
    <app-auth-dialog *ngIf="authOpen && !auth.authenticated" [mode]="authMode"
      (modeChange)="authMode = $event" (close)="authOpen = false"
      (signedIn)="onAuthenticated()"></app-auth-dialog>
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
          <span class="avatar">{{displayName.charAt(0)}}</span>
          <span><b>{{displayName}}</b><small>{{profile?.role ? roleName(profile?.role ?? '') : auth.localPreviewMode ? 'Mode démo local' : auth.roleLabel}}</small></span>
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
        <app-user-profile *ngIf="section === 'profile'"
          [profile]="profile" [loading]="profileLoading" [error]="profileError"
          [authUsername]="auth.username" (retry)="loadProfile()"></app-user-profile>

        <section class="panel" *ngIf="section !== 'dashboard' && section !== 'profile' && section !== 'notifications' && section !== 'reservations'">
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
  authOpen = false;
  authMode: AuthMode = 'login';
  profile: UserProfile | null = null;
  profileLoading = false;
  profileError = '';

  readonly menu: { id: Section; label: string; icon: string }[] = [
    { id: 'dashboard', label: 'Tableau de bord', icon: 'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z' },
    { id: 'profile', label: 'Mon profil', icon: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm-8 9a8 8 0 0 1 16 0' },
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
      if (this.auth.authenticated) void this.loadProfile();
    } catch {
      this.error = 'Impossible d’initialiser la session.';
      this.ready = true;
    }
  }

  showAuth(mode: AuthMode): void {
    this.authMode = mode;
    this.authOpen = true;
  }

  onAuthenticated(): void {
    this.authOpen = false;
    this.ready = true;
    void this.loadProfile();
  }

  get title(): string {
    return this.menu.find(item => item.id === this.section)?.label ?? 'StayEasy';
  }

  get displayName(): string {
    const name = `${this.profile?.prenom ?? ''} ${this.profile?.nom ?? ''}`.trim();
    return name || this.auth.username;
  }

  roleName(role: string): string {
    if (role === 'PROPRIETAIRE') return 'Propriétaire';
    if (role === 'EQUIPE_TECHNIQUE') return 'Équipe technique';
    if (role === 'VOYAGEUR_ETUDIANT') return 'Voyageur / Étudiant';
    return 'Utilisateur';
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
    if (section === 'profile') {
      if (!this.profile && !this.profileLoading) void this.loadProfile();
      return;
    }
    if (section !== 'dashboard' && section !== 'notifications' && section !== 'reservations') {
      void this.load();
    }
  }

  async loadProfile(): Promise<void> {
    if (this.profileLoading) return;
    this.profileLoading = true;
    this.profileError = '';
    try {
      if (this.auth.localPreviewMode) {
        this.profile = {
          id: 0,
          keycloakId: null,
          nom: null,
          prenom: 'Démo locale',
          email: null,
          telephone: null,
          role: 'VOYAGEUR_ETUDIANT',
          statut: 'ACTIF',
          dateInscription: null,
        };
        return;
      }

      await this.auth.refresh();
      this.profile = await this.api.get<UserProfile>('/api/users/me');
    } catch (error) {
      this.profileError = error instanceof Error && error.message
        ? error.message
        : 'Impossible de charger votre profil. Vérifiez le Gateway et le microservice User.';
    } finally {
      this.profileLoading = false;
    }
  }

  async load(): Promise<void> {
    const paths: Record<Exclude<Section, 'dashboard' | 'profile' | 'notifications' | 'reservations'>, string> = {
      hebergements: '/api/accommodations',
      factures: '/api/invoices',
      colocation: '/api/v1/shared-stays',
      maintenance: '/api/maintenances',
    };
    if (this.section === 'dashboard' || this.section === 'profile' || this.section === 'notifications' || this.section === 'reservations') return;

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
