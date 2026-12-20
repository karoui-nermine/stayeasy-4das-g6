import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';
import { ColocationComponent } from './colocation.component';

type Section = 'dashboard'|'hebergements'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, ColocationComponent],
  template: `
  <div class="layout" *ngIf="ready; else loading">
    <aside class="sidebar">
      <div class="brand-row"><div class="brand" role="img" aria-label="Logo StayEasy"></div><span>StayEasy</span></div>
      <p class="muted">ESPACE PERSONNEL</p>
      <button *ngFor="let item of menu" [class.active]="section===item.id" (click)="open(item.id)" [attr.title]="item.label"><svg viewBox="0 0 24 24"><path [attr.d]="item.icon"/></svg><span class="lbl">{{item.label}}</span><b *ngIf="section===item.id">›</b></button>
      <div class="user"><span class="avatar">{{(auth.username || '?').charAt(0)}}</span><span><b>{{auth.username}}</b><small>Connecté via Keycloak</small></span><button class="logout" (click)="auth.logout()" aria-label="Déconnexion">↗</button></div>
    </aside>
    <main>
      <header *ngIf="section!=='colocation'"><div><small>PLATEFORME DE SÉJOURS & BIEN-ÊTRE</small><h1>{{title}}</h1></div><span class="pill">StayEasy</span></header>
      <p class="error" *ngIf="error">{{error}}</p>
      <app-colocation *ngIf="section==='colocation'"></app-colocation>
      <section class="stats" *ngIf="section==='dashboard'">
        <article class="stat"><small>Hébergements</small><strong>{{counts.accommodations}}</strong></article>
        <article class="stat"><small>Réservations</small><strong>{{counts.reservations}}</strong></article>
        <article class="stat"><small>Factures</small><strong>{{counts.invoices}}</strong></article>
        <article class="stat"><small>Notifications</small><strong>{{counts.notifications}}</strong></article>
      </section>
      <section class="panel" *ngIf="section!=='colocation'">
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
  ready = false; section: Section = 'colocation'; rows: any[] = []; error = '';
  counts = { accommodations: 0, reservations: 0, invoices: 0, notifications: 0 };
  menu: {id: Section; label: string; icon:string}[] = [
    {id:'dashboard',label:'Tableau de bord',icon:'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z'},
    {id:'hebergements',label:'Hébergements',icon:'M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6'},
    {id:'reservations',label:'Réservations',icon:'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4'},
    {id:'factures',label:'Factures',icon:'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6M9 16h3'},
    {id:'notifications',label:'Notifications',icon:'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0'},
    {id:'colocation',label:'Colocation',icon:'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6'},
    {id:'maintenance',label:'Maintenance',icon:'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z'}
  ];
  constructor(public auth: AuthService, private api: ApiService) {}
  async ngOnInit(): Promise<void> {
    if (new URLSearchParams(window.location.search).get('preview') === '1') { this.section = 'colocation'; this.ready = true; return; }
    try { await this.auth.init(); this.ready = true; if (this.section !== 'colocation') await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que Keycloak est démarré sur le port 8180.'; this.ready = true; }
  }
  get title(): string { return this.menu.find(x => x.id === this.section)?.label ?? 'StayEasy'; }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void { this.section = section; if (section !== 'colocation') void this.load(); }
  async load(): Promise<void> {
    this.error = ''; this.rows = [];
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
