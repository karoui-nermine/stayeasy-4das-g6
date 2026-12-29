import { Component, ElementRef, HostListener } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';
import { AppNotification, KIND_META, NotificationsComponent, notificationKind, relativeTime } from './notifications.component';
import { DashboardComponent } from './dashboard.component';
import { LandingComponent } from './landing.component';
import { AuthDialogComponent, AuthMode } from './auth-dialog.component';
import { ReservationsComponent } from './reservation/reservations.component';
import { AccommodationsComponent } from './accommodations.component';
import { RoomsComponent } from './rooms.component';
import { InvoicesComponent } from './invoices.component';
import { DemoCheckoutComponent } from './invoices/demo-checkout.component';
import { WheelGameComponent } from './wheel-game.component';
import { AppSection, canAccessSection } from './role-access';
import { MaintenanceComponent } from './maintenance/maintenance.component';
import { ColocationComponent } from './colocation.component';

type Section = AppSection;
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, DemoCheckoutComponent, NotificationsComponent, DashboardComponent, LandingComponent, AuthDialogComponent, ReservationsComponent, AccommodationsComponent, RoomsComponent, InvoicesComponent, WheelGameComponent, MaintenanceComponent, ColocationComponent],
  template: `
  <app-landing *ngIf="ready && !auth.authenticated"
    (loginRequested)="showAuth('login')" (registerRequested)="showAuth('register')"></app-landing>
  <app-auth-dialog *ngIf="authOpen && (!auth.authenticated || auth.localPreviewMode)" [mode]="authMode" [error]="auth.keycloakError"
    (modeChange)="authMode = $event" (close)="authOpen = false; auth.keycloakError = ''"
    (signedIn)="onAuthenticated()"></app-auth-dialog>
  <app-demo-checkout *ngIf="demoPayment && ready && auth.authenticated"></app-demo-checkout>
  <div class="layout" *ngIf="ready && auth.authenticated && !demoPayment; else loadingOrNothing">
    <aside class="sidebar">
      <div class="brand-row"><div class="brand" role="img" aria-label="Logo StayEasy"></div>StayEasy</div>
      <p class="muted">Espace personnel</p>
      <button *ngFor="let item of visibleMenu" [class.active]="section===item.id" (click)="open(item.id)" [attr.title]="item.label">
        <svg viewBox="0 0 24 24"><path [attr.d]="item.icon"/></svg><span class="lbl">{{item.label}}</span>
        <span class="badge" *ngIf="item.id==='notifications' && unread">{{unread}}</span>
      </button>
      <div class="user">
        <span class="avatar">{{(auth.username || '?').charAt(0)}}</span>
        <span class="user-id"><b [title]="auth.username">{{auth.username}}</b><small>{{auth.roleLabel}}</small></span>
        <button class="logout" (click)="auth.logout()" title="Déconnexion" aria-label="Déconnexion">
          <svg viewBox="0 0 24 24"><path d="M9 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h3M16 17l5-5-5-5M21 12H9"/></svg>
        </button>
      </div>
    </aside>
    <main>
      <header>
        <div><small>StayEasy <span>/</span> <b>{{title}}</b></small><h1>{{title}}</h1></div>
        <div class="top-actions">
          <form class="top-search" (ngSubmit)="search()">
            <svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
            <input #globalSearch [(ngModel)]="searchQuery" name="globalSearch" placeholder="Rechercher un séjour…" aria-label="Rechercher un hébergement">
            <kbd>Ctrl K</kbd>
          </form>
          <div class="notif-wrap">
            <button class="top-btn bell-btn" [class.on]="notifOpen" [class.ringing]="unread && !notifOpen" (click)="toggleNotif()" title="Notifications" aria-label="Notifications" [attr.aria-expanded]="notifOpen">
              <svg viewBox="0 0 24 24"><path d="M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0"/></svg><i *ngIf="unread"></i>
            </button>
            <div class="notif-pop" *ngIf="notifOpen" role="dialog" aria-label="Notifications">
              <div class="np-head">
                <div><b>Notifications</b><small>{{unread ? unread + ' non lue' + (unread > 1 ? 's' : '') : 'Tout est lu'}}</small></div>
                <button class="np-x" (click)="notifOpen=false" aria-label="Fermer">×</button>
              </div>
              <div class="np-list" *ngIf="notifState==='ok' && notifs.length; else npEmpty">
                <button *ngFor="let n of notifs; index as i" class="np-item" [style.--i]="i" [attr.data-kind]="kind(n)" [class.unread]="!n.readAt" (click)="openNotif(n)">
                  <span class="np-ico"><svg viewBox="0 0 24 24"><path [attr.d]="kindMeta[kind(n)].icon"/></svg></span>
                  <span class="np-body">
                    <span class="np-row"><b>{{n.title}}</b><time>{{relative(n.createdAt)}}</time></span>
                    <small>{{n.message}}</small>
                  </span>
                </button>
              </div>
              <ng-template #npEmpty>
                <div class="np-skel" *ngIf="notifState==='loading'" role="status" aria-label="Chargement"><p *ngFor="let s of [1,2,3]"><i></i><span><b></b><em></em></span></p></div>
                <div class="np-empty" *ngIf="notifState!=='loading'"><svg viewBox="0 0 24 24"><path d="M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0"/></svg>{{notifState==='down' ? 'Service Notification indisponible' : 'Aucune notification'}}</div>
              </ng-template>
              <button class="np-all" (click)="notifOpen=false; open('notifications')">Voir toutes les notifications →</button>
            </div>
          </div>
        </div>
      </header>
      <p class="error" *ngIf="error">{{error}} <button *ngIf="requiresLogin" type="button" (click)="showAuth('login')">Se connecter</button></p>
      <app-dashboard *ngIf="section==='dashboard'" [refreshTrigger]="dataRefreshKey"
        (navigate)="open($event)" (unreadChange)="unread=$event"></app-dashboard>
      <app-notifications *ngIf="section==='notifications'" (unreadChange)="unread=$event"></app-notifications>
      <app-accommodations *ngIf="section==='hebergements'" [refreshTrigger]="dataRefreshKey"
        [searchQuery]="searchQuery"
        (loginRequested)="showAuth('login')"></app-accommodations>
      <app-rooms *ngIf="section==='chambres'" [refreshTrigger]="dataRefreshKey"
        (loginRequested)="showAuth('login')"></app-rooms>
      <app-reservations *ngIf="section==='reservations'" [refreshTrigger]="dataRefreshKey"
        [searchQuery]="searchQuery" (loginRequested)="showAuth('login')"></app-reservations>
      <app-invoices *ngIf="section==='factures'"></app-invoices>
      <app-wheel-game *ngIf="section==='jeu'"></app-wheel-game>
      <app-maintenance *ngIf="section==='maintenance'"></app-maintenance>
      <app-colocation *ngIf="section==='colocation'" (navigate)="open($event)"></app-colocation>
      <section class="panel" *ngIf="section!=='notifications' && section!=='dashboard' && section!=='reservations' && section!=='hebergements' && section!=='chambres' && section!=='factures' && section!=='jeu' && section!=='maintenance' && section!=='colocation'">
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
  <ng-template #loadingOrNothing><div class="loading" *ngIf="!ready">Connexion à StayEasy…</div></ng-template>`,
})
export class AppComponent {
  notifOpen = false; notifs: AppNotification[] = []; notifState: 'loading'|'ok'|'down' = 'loading';
  kindMeta = KIND_META;
  authOpen = false;
  authMode: AuthMode = 'login';
  unread = 0; ready = false; section: Section = window.location.pathname === '/payment-return' ? 'factures' : 'dashboard'; rows: any[] = []; error = '';
  /** Page de paiement simulée, affichée seule comme le ferait un prestataire de paiement. */
  readonly demoPayment = window.location.pathname === '/paiement-demo';
  requiresLogin = false; dataRefreshKey = 0; searchQuery = '';
  menu: {id: Section; label: string; icon: string}[] = [
    {id:'dashboard',label:'Tableau de bord',icon:'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z'},
    {id:'hebergements',label:'Hébergements',icon:'M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6'},
    {id:'chambres',label:'Chambres',icon:'M2 12h20v8H2zM5 12V6h6v6m2 0V9h6v3'},
    {id:'reservations',label:'Réservations',icon:'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4'},
    {id:'factures',label:'Factures',icon:'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6M9 16h3'},
    {id:'jeu',label:'Roue des escapades',icon:'M12 3v3m0 12v3M3 12h3m12 0h3M5.6 5.6l2.1 2.1m8.6 8.6 2.1 2.1m0-12.8-2.1 2.1m-8.6 8.6-2.1 2.1M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8Z'},
    {id:'notifications',label:'Notifications',icon:'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0'},
    {id:'colocation',label:'Colocation',icon:'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6'},
    {id:'maintenance',label:'Maintenance',icon:'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z'}
  ];
  private unreadTimer = 0;
  constructor(public auth: AuthService, private api: ApiService, private host: ElementRef<HTMLElement>) {}
  showAuth(mode: AuthMode): void { this.authMode = mode; this.authOpen = true; this.requiresLogin = false; }
  onAuthenticated(): void {
    this.authOpen = false;
    if (!this.canAccess(this.section)) this.section = 'dashboard';
    this.dataRefreshKey++;
    void this.load();
  }
  kind(n: AppNotification) { return notificationKind(n); }
  relative(iso: string) { return relativeTime(iso); }
  /** Ouvre / ferme le panneau de la cloche ; les notifications ne sont chargées qu'à l'ouverture. */
  async toggleNotif(): Promise<void> {
    this.notifOpen = !this.notifOpen;
    if (!this.notifOpen) return;
    this.notifState = 'loading';
    try {
      await this.auth.refresh();
      const list = await this.api.get<AppNotification[]>('/api/notifications');
      const sorted = [...(list ?? [])].sort((a, b) => b.createdAt.localeCompare(a.createdAt));
      this.notifs = sorted.slice(0, 6);
      this.unread = sorted.filter(n => !n.readAt).length;
      this.notifState = 'ok';
    } catch { this.notifState = 'down'; }
  }
  /** Met à jour le compteur de la cloche sans recharger la page (nouvelle réservation, paiement...). */
  private async refreshUnread(): Promise<void> {
    if (!this.auth.authenticated || this.notifOpen || document.hidden) return;
    try {
      const list = await this.api.get<AppNotification[]>('/api/notifications');
      this.unread = (list ?? []).filter(n => !n.readAt).length;
    } catch { /* service indisponible : on garde le dernier compteur */ }
  }
  async openNotif(n: AppNotification): Promise<void> {
    if (!n.readAt) {
      try {
        const upd = await this.api.patch<AppNotification>(`/api/notifications/${n.id}/read`, {});
        n.readAt = upd?.readAt ?? new Date().toISOString();
        this.unread = Math.max(0, this.unread - 1);
      } catch { /* on ouvre quand même la page */ }
    }
    this.notifOpen = false;
    this.open('notifications');
  }
  @HostListener('document:click', ['$event'])
  onDocClick(e: MouseEvent): void {
    if (!this.notifOpen) return;
    const wrap = this.host.nativeElement.querySelector('.notif-wrap');
    if (wrap && !wrap.contains(e.target as Node)) this.notifOpen = false;
  }
  @HostListener('document:keydown.escape') onEsc(): void { this.notifOpen = false; }
  @HostListener('document:keydown', ['$event'])
  onSearchShortcut(event: KeyboardEvent): void {
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
      event.preventDefault();
      this.host.nativeElement.querySelector<HTMLInputElement>('.top-search input')?.focus();
    }
  }
  search(): void {
    if (!this.searchQuery.trim()) return;
    this.open('hebergements');
  }
  ngOnDestroy(): void { window.clearInterval(this.unreadTimer); }
  async ngOnInit(): Promise<void> {
    this.unreadTimer = window.setInterval(() => void this.refreshUnread(), 15000);
    try { await this.auth.init(); this.ready = true; if (this.auth.keycloakError) this.showAuth('login'); if (this.auth.authenticated) await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que l’API Gateway et le service User sont démarrés.'; this.ready = true; }
  }
  get visibleMenu() { return this.menu.filter(item => this.canAccess(item.id)); }
  canAccess(section: Section): boolean { return canAccessSection(this.auth.roles, section); }
  get title(): string { return this.menu.find(x => x.id === this.section)?.label ?? 'StayEasy'; }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void {
    if (!this.canAccess(section)) {
      this.error = 'Votre rôle ne permet pas d’accéder à cette rubrique.';
      return;
    }
    this.error = '';
    this.requiresLogin = false;
    this.section = section;
    if (section === 'reservations') {
      this.error = '';
      return;
    }
    void this.load();
  }
  async load(): Promise<void> {
    this.error = ''; this.rows = [];
    if (this.section === 'notifications' || this.section === 'dashboard' || this.section === 'reservations') return;
    if (this.section === 'hebergements' || this.section === 'chambres' || this.section === 'maintenance' || this.section === 'colocation') return;
    const paths: Partial<Record<Section,string>> = {
      factures:'/api/invoices', colocation:'/api/v1/shared-stays',
      maintenance:'/api/maintenances'
    };
    const path = paths[this.section];
    if (!path) return;
    try {
      await this.auth.refresh();
      const result = await this.api.get<any>(path);
      this.rows = Array.isArray(result) ? result : (result ? [result] : []);
    } catch (e: any) {
      this.requiresLogin = e?.status === 401;
      this.error = this.requiresLogin
        ? 'Votre session est absente ou expirée. Connectez-vous pour charger les données.'
        : 'Impossible de charger les données. Vérifiez la Gateway et les microservices.';
    }
  }
}