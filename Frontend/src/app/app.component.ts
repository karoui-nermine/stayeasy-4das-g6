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

type Section = 'dashboard'|'hebergements'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, NotificationsComponent, DashboardComponent, LandingComponent, AuthDialogComponent, ReservationsComponent],
  template: `
  <app-landing *ngIf="ready && !auth.authenticated"
    (loginRequested)="showAuth('login')" (registerRequested)="showAuth('register')"></app-landing>
  <app-auth-dialog *ngIf="authOpen && !auth.authenticated" [mode]="authMode"
    (modeChange)="authMode = $event" (close)="authOpen = false"
    (signedIn)="onAuthenticated()"></app-auth-dialog>
  <div class="layout" *ngIf="ready && auth.authenticated; else loadingOrNothing">
    <aside class="sidebar">
      <div class="brand-row"><div class="brand" role="img" aria-label="Logo StayEasy"></div>StayEasy</div>
      <p class="muted">Espace personnel</p>
      <button *ngFor="let item of menu" [class.active]="section===item.id" (click)="open(item.id)" [attr.title]="item.label">
        <svg viewBox="0 0 24 24"><path [attr.d]="item.icon"/></svg><span class="lbl">{{item.label}}</span>
        <span class="badge" *ngIf="item.id==='notifications' && unread">{{unread}}</span>
      </button>
      <div class="user">
        <span class="avatar">{{(auth.username || '?').charAt(0)}}</span>
        <span><b>{{auth.username}}</b><small>{{auth.roleLabel}}</small></span>
        <button class="logout" (click)="auth.logout()" title="Déconnexion" aria-label="Déconnexion">
          <svg viewBox="0 0 24 24"><path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 17l5-5-5-5M15 12H4"/></svg>
        </button>
      </div>
    </aside>
    <main>
      <header>
        <div><small>StayEasy <span>/</span> <b>{{title}}</b></small><h1>{{title}}</h1></div>
        <div class="top-actions">
          <div class="top-search"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>Rechercher un séjour…<kbd>Ctrl K</kbd></div>
          <div class="notif-wrap">
            <button class="top-btn" [class.on]="notifOpen" (click)="toggleNotif()" title="Notifications" aria-label="Notifications" [attr.aria-expanded]="notifOpen">
              <svg viewBox="0 0 24 24"><path d="M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0"/></svg><i *ngIf="unread"></i>
            </button>
            <div class="notif-pop" *ngIf="notifOpen" role="dialog" aria-label="Notifications">
              <div class="np-head">
                <div><b>Notifications</b><small>{{unread ? unread + ' non lue' + (unread > 1 ? 's' : '') : 'Tout est lu'}}</small></div>
                <button class="np-x" (click)="notifOpen=false" aria-label="Fermer">×</button>
              </div>
              <div class="np-list" *ngIf="notifState==='ok' && notifs.length; else npEmpty">
                <button *ngFor="let n of notifs" class="np-item" [attr.data-kind]="kind(n)" [class.unread]="!n.readAt" (click)="openNotif(n)">
                  <span class="np-ico"><svg viewBox="0 0 24 24"><path [attr.d]="kindMeta[kind(n)].icon"/></svg></span>
                  <span class="np-body">
                    <span class="np-row"><b>{{n.title}}</b><time>{{relative(n.createdAt)}}</time></span>
                    <small>{{n.message}}</small>
                  </span>
                </button>
              </div>
              <ng-template #npEmpty>
                <div class="np-empty">{{notifState==='loading' ? 'Chargement…' : notifState==='down' ? 'Service Notification indisponible' : 'Aucune notification'}}</div>
              </ng-template>
              <button class="np-all" (click)="notifOpen=false; open('notifications')">Voir toutes les notifications →</button>
            </div>
          </div>
        </div>
      </header>
      <p class="error" *ngIf="error">{{error}}</p>
      <app-dashboard *ngIf="section==='dashboard'" (navigate)="open($event)" (unreadChange)="unread=$event"></app-dashboard>
      <app-notifications *ngIf="section==='notifications'" (unreadChange)="unread=$event"></app-notifications>
      <app-reservations *ngIf="section==='reservations'"></app-reservations>
      <section class="panel" *ngIf="section!=='notifications' && section!=='dashboard' && section!=='reservations'">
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
  unread = 0; ready = false; section: Section = 'dashboard'; rows: any[] = []; error = '';
  menu: {id: Section; label: string; icon: string}[] = [
    {id:'dashboard',label:'Tableau de bord',icon:'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z'},
    {id:'hebergements',label:'Hébergements',icon:'M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6'},
    {id:'reservations',label:'Réservations',icon:'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4'},
    {id:'factures',label:'Factures',icon:'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6M9 16h3'},
    {id:'notifications',label:'Notifications',icon:'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0'},
    {id:'colocation',label:'Colocation',icon:'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6'},
    {id:'maintenance',label:'Maintenance',icon:'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z'}
  ];
  constructor(public auth: AuthService, private api: ApiService, private host: ElementRef<HTMLElement>) {}
  showAuth(mode: AuthMode): void { this.authMode = mode; this.authOpen = true; }
  onAuthenticated(): void { this.authOpen = false; void this.load(); }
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
  async ngOnInit(): Promise<void> {
    try { await this.auth.init(); this.ready = true; if (this.auth.authenticated) await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que l’API Gateway et le service User sont démarrés.'; this.ready = true; }
  }
  get title(): string { return this.menu.find(x => x.id === this.section)?.label ?? 'StayEasy'; }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void {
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
    const paths: Record<Section,string> = {
      dashboard:'/api/accommodations', hebergements:'/api/accommodations',
      reservations:'/api/reservations', factures:'/api/invoices',
      notifications:'/api/notifications', colocation:'/api/v1/shared-stays',
      maintenance:'/api/maintenances'
    };
    try {
      await this.auth.refresh();
      const result = await this.api.get<any>(paths[this.section]);
      this.rows = Array.isArray(result) ? result : (result ? [result] : []);
    } catch (e) { this.error = 'Impossible de charger les données. Vérifiez la Gateway et les microservices.'; }
  }
}