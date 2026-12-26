import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from './auth.service';
import { ApiService } from './api.service';
import { IconComponent, IconName } from './icon.component';
import { InvoicesComponent } from './invoices/invoices.component';

type Section = 'dashboard'|'hebergements'|'reservations'|'factures'|'notifications'|'colocation'|'maintenance';
@Component({
  selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule, IconComponent, InvoicesComponent],
  template: `
  <div class="layout" *ngIf="ready; else loading">
    <aside class="sidebar">
      <div class="brand-row"><span class="brand-tile"></span><span class="brand-txt"><strong>StayEasy</strong><small>ESPACE PERSONNEL</small></span>
        <button class="nav-toggle" type="button" aria-controls="menu" [attr.aria-expanded]="menuOpen" [attr.aria-label]="menuOpen ? 'Fermer le menu' : 'Ouvrir le menu'" (click)="menuOpen=!menuOpen"><app-icon [name]="menuOpen ? 'close' : 'menu'" [size]="22"/></button></div>
      <div id="menu" class="nav-body" [class.open]="menuOpen">
        <p class="nav-label">MENU</p>
        <nav class="nav" aria-label="Menu principal">
          <button *ngFor="let item of menu" type="button" class="nav-item" [class.active]="section===item.id" [attr.aria-current]="section===item.id ? 'page' : null" (click)="open(item.id)">
            <span class="nav-ico"><app-icon [name]="item.icon"/></span><span class="nav-txt">{{item.label}}</span></button>
        </nav>
        <div class="user"><span class="avatar" aria-hidden="true">{{initial}}</span><span class="user-txt"><b>{{auth.username}}</b><small>Connecté via Keycloak</small></span>
          <button class="logout" type="button" aria-label="Déconnexion" title="Déconnexion" (click)="auth.logout()"><app-icon name="logout"/></button></div>
      </div>
    </aside>
    <main>
      <header><p class="crumb">StayEasy <span>/</span> <b>{{title}}</b></p></header>
      <section class="welcome banner" *ngIf="section!=='factures'">
        <div><h1>{{section==='dashboard' ? 'Bonjour, ' + auth.username : title}}</h1><p>{{intro}}</p>
          <div class="banner-actions"><button class="welcome-btn" type="button" *ngIf="section==='dashboard'" (click)="open('factures')"><app-icon name="receipt"/>Voir les factures</button>
            <button class="banner-icon" type="button" aria-label="Actualiser" title="Actualiser" (click)="load()"><app-icon name="refresh"/></button></div></div>
        <span class="banner-mark" aria-hidden="true"><app-icon [name]="icon" [size]="150"/></span>
      </section>
      <p class="error" *ngIf="error">{{error}}</p>
      <section class="stats" *ngIf="section==='dashboard'">
        <article class="stat" *ngFor="let c of cards"><span class="stat-ico"><app-icon [name]="c.icon" [size]="20"/></span><strong [class.off]="counts[c.key]==='indisponible'">{{counts[c.key]}}</strong><small>{{c.label}}</small></article>
      </section>
      <app-invoices *ngIf="section==='factures'" [paymentReturn]="paymentReturn"></app-invoices>
      <section class="panel" *ngIf="section!=='factures'">
        <div class="panel-head"><div><h2>{{section==='dashboard' ? 'Hébergements' : title}}</h2><p>Consulte les informations disponibles depuis les microservices StayEasy.</p></div></div>
        <div class="table-wrap" *ngIf="rows.length; else empty">
          <table><thead><tr><th *ngFor="let col of columns">{{col}}</th></tr></thead>
          <tbody><tr *ngFor="let row of rows"><td *ngFor="let col of keys">{{display(row[col])}}</td></tr></tbody></table>
        </div>
        <ng-template #empty><div class="empty">{{busy ? 'Chargement…' : 'Aucune donnée à afficher pour cette rubrique, ou service indisponible.'}}</div></ng-template>
      </section>
      <footer>StayEasy · Prenez le temps de vous ressourcer.</footer>
    </main>
  </div>
  <ng-template #loading><div class="loading">Connexion à StayEasy…</div></ng-template>`,
})
export class AppComponent {
  ready = false; section: Section = 'dashboard'; rows: any[] = []; error = '';
  counts: Record<'accommodations'|'reservations'|'invoices'|'notifications', number|string> = { accommodations: 0, reservations: 0, invoices: 0, notifications: 0 };
  paymentReturn = false; busy = false;
  menuOpen = false; // menu replié sur téléphone
  menu: {id: Section; label: string; icon: IconName; intro: string}[] = [
    {id:'dashboard',label:'Tableau de bord',icon:'grid',intro:'Retrouve ici l\'essentiel de StayEasy : hébergements, réservations, factures et notifications.'},
    {id:'hebergements',label:'Hébergements',icon:'home',intro:'Les logements proposés sur StayEasy.'},
    {id:'reservations',label:'Réservations',icon:'calendar',intro:'Les séjours réservés, avec leurs dates et leur statut.'},
    {id:'factures',label:'Factures',icon:'receipt',intro:''},
    {id:'notifications',label:'Notifications',icon:'bell',intro:'Les messages envoyés par StayEasy.'},
    {id:'colocation',label:'Colocation',icon:'users',intro:'Les séjours partagés entre voyageurs.'},
    {id:'maintenance',label:'Maintenance',icon:'tool',intro:'Les problèmes signalés dans les logements et leur avancement.'}
  ];
  readonly cards: {key: 'accommodations'|'reservations'|'invoices'|'notifications'; label: string; icon: IconName}[] = [
    {key:'accommodations',label:'Hébergements',icon:'home'},{key:'reservations',label:'Réservations',icon:'calendar'},
    {key:'invoices',label:'Factures',icon:'receipt'},{key:'notifications',label:'Notifications',icon:'bell'}
  ];
  constructor(public auth: AuthService, private api: ApiService) {}
  async ngOnInit(): Promise<void> {
    try { await this.auth.init();
      if (window.location.pathname.startsWith('/payment-return')) { // retour de la page de paiement Mollie
        this.paymentReturn = true; this.section = 'factures'; window.history.replaceState(null, '', '/');
      }
      this.ready = true; await this.load(); }
    catch (e) { this.error = 'Connexion impossible. Vérifiez que Keycloak est démarré sur le port 8180.'; this.ready = true; }
  }
  private get current() { return this.menu.find(x => x.id === this.section)!; }
  get title(): string { return this.current.label; }
  get intro(): string { return this.current.intro; }
  get icon(): IconName { return this.current.icon; }
  get initial(): string { return (this.auth.username || '?').charAt(0).toUpperCase(); }
  get columns(): string[] { return this.rows.length ? Object.keys(this.rows[0]).slice(0,6) : []; }
  get keys(): string[] { return this.columns; }
  display(value: unknown): string { return value === null || value === undefined ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value); }
  open(section: Section): void { this.section = section; this.paymentReturn = false; this.menuOpen = false; void this.load(); }
  async load(): Promise<void> {
    this.error = ''; this.rows = []; this.busy = false;
    const section = this.section; // une réponse tardive ne doit pas remplir la page suivante
    if (this.section === 'factures') return; // géré par InvoicesComponent
    if (this.section === 'dashboard') void this.loadCounts();
    const paths: Record<Section,string> = {
      dashboard:'/api/accommodations', hebergements:'/api/accommodations',
      reservations:'/api/reservations', factures:'/api/invoices',
      notifications:'/api/notifications', colocation:'/api/v1/shared-stays',
      maintenance:'/api/maintenances'
    };
    this.busy = true;
    try {
      await this.auth.refresh();
      const result = await this.api.get<any>(paths[section]);
      if (section !== this.section) return;
      this.rows = Array.isArray(result) ? result : (result ? [result] : []);
    } catch (e) { if (section === this.section) this.error = 'Impossible de charger les données. Vérifiez la Gateway et les microservices.'; }
    if (section === this.section) this.busy = false;
  }
  /** Un service arrêté n'empêche pas d'afficher les autres compteurs. */
  private async loadCounts(): Promise<void> {
    const count = async (path: string): Promise<number|string> => {
      try { const r = await this.api.get<any>(path); return Array.isArray(r) ? r.length : r?.totalElements ?? 0; }
      catch { return 'indisponible'; }
    };
    await this.auth.refresh().catch(() => undefined);
    const [accommodations, reservations, invoices, notifications] = await Promise.all(
      ['/api/accommodations', '/api/reservations', '/api/invoices', '/api/notifications'].map(count));
    this.counts = { accommodations, reservations, invoices, notifications };
  }
}