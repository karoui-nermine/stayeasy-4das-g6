import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';
import { MaintenanceComponent } from './maintenance/maintenance.component';
import { MtIconComponent } from './maintenance/mt-icon.component';

type Section = 'dashboard'|'hebergements'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, MaintenanceComponent, MtIconComponent],
  template: `
  <div class="layout" *ngIf="ready; else loading">
    <aside class="sidebar">
      <div class="brand-row">
        <div class="brand-tile" role="img" aria-label="Logo StayEasy"></div>
        <div class="brand-txt"><strong>StayEasy</strong><small>ESPACE PERSONNEL</small></div>
      </div>
      <p class="nav-label">MENU</p>
      <nav class="nav">
        <button *ngFor="let item of menu" class="nav-item" [class.active]="section===item.id" (click)="open(item.id)">
          <span class="nav-ico"><mt-icon [name]="item.icon" [size]="17" /></span>
          <span class="nav-txt">{{item.label}}</span>
          <em class="nav-badge" *ngIf="item.id==='notifications' && counts.notifications">{{counts.notifications}}</em>
        </button>
      </nav>
      <div class="user">
        <span class="avatar">{{initial}}</span>
        <div class="user-txt"><b>{{auth.username}}</b><small>{{auth.localMode ? 'Mode local' : 'Connecté via Keycloak'}}</small></div>
        <button class="logout" (click)="auth.logout()" title="Déconnexion" aria-label="Déconnexion"><mt-icon name="logout" [size]="17" /></button>
      </div>
    </aside>
    <main>
      <header *ngIf="section!=='maintenance'"><div><p class="crumb">StayEasy <span>/</span> <b>{{title}}</b></p><h1>{{title}}</h1></div></header>
      <p class="error" *ngIf="error">{{error}}</p>
      <app-maintenance *ngIf="section==='maintenance'" />
      <section class="welcome" *ngIf="section==='dashboard'">
        <span class="welcome-chip">Bienvenue sur StayEasy</span>
        <h2>Bonjour, {{auth.username | titlecase}}</h2>
        <p>Retrouvez vos hébergements, réservations, factures et demandes de maintenance au même endroit.</p>
        <button class="welcome-btn" (click)="open('hebergements')">Découvrir les hébergements <mt-icon name="arrow" [size]="16" /></button>
      </section>
      <section class="stats" *ngIf="section==='dashboard'">
        <article class="stat"><span class="stat-ico"><mt-icon name="home" [size]="19" /></span><strong>{{counts.accommodations}}</strong><small>Hébergements</small></article>
        <article class="stat"><span class="stat-ico"><mt-icon name="calendar" [size]="19" /></span><strong>{{counts.reservations}}</strong><small>Réservations</small></article>
        <article class="stat"><span class="stat-ico"><mt-icon name="receipt" [size]="19" /></span><strong>{{counts.invoices}}</strong><small>Factures</small></article>
        <article class="stat"><span class="stat-ico"><mt-icon name="bell" [size]="19" /></span><strong>{{counts.notifications}}</strong><small>Notifications</small></article>
      </section>
      <section class="panel" *ngIf="section!=='maintenance'">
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
  counts = { accommodations: 0, reservations: 0, invoices: 0, notifications: 0 };
  menu: {id: Section; label: string; icon: string}[] = [
    {id:'dashboard',label:'Tableau de bord',icon:'grid'},{id:'hebergements',label:'Hébergements',icon:'home'},
    {id:'reservations',label:'Réservations',icon:'calendar'},{id:'factures',label:'Factures',icon:'receipt'},
    {id:'notifications',label:'Notifications',icon:'bell'},{id:'colocation',label:'Colocation',icon:'users'},
    {id:'maintenance',label:'Maintenance',icon:'wrench'}
  ];
  constructor(public auth: AuthService, private api: ApiService) {}
  /** Première lettre du nom, affichée dans la pastille de l'utilisateur (menu latéral). */
  get initial(): string { return (this.auth.username || '?').charAt(0).toUpperCase(); }
  async ngOnInit(): Promise<void> {
    // Rubrique choisie dans l'URL (ex. http://localhost:4200/#maintenance ou #maintenance/suivi) : elle reste ouverte après un rechargement
    // (au retour de Keycloak, l'adresse vaut un instant « #maintenance&state=...&code=... » : on coupe aussi sur « & »)
    const fromUrl = window.location.hash.slice(1).split(/[/&]/)[0] as Section;
    if (this.menu.some(x => x.id === fromUrl)) this.section = fromUrl;
    try { await this.auth.init(); this.ready = true; await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que Keycloak est démarré sur le port 8180.'; this.ready = true; }
  }
  get title(): string { return this.menu.find(x => x.id === this.section)?.label ?? 'StayEasy'; }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void { this.section = section; history.replaceState(null, '', '#' + section); void this.load(); }
  async load(): Promise<void> {
    this.error = ''; this.rows = [];
    // La page Maintenance charge elle-même ses données (MaintenanceComponent)
    if (this.section === 'maintenance') return;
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