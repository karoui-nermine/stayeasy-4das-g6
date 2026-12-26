import { Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { SERVICE_PORTS } from './config';
import { canAccessSection as hasRoleAccess } from './role-access';
import { Accommodation, Room } from './accommodation.service';
import { destinationPhotoUrl } from './destination-photo';
import { AppNotification, KIND_META, notificationKind, relativeTime } from './notifications.component';
import { Reservation } from './reservation/reservation.service';

/** Rubriques vers lesquelles le tableau de bord peut naviguer (identiques au menu). */
export type DashSection = 'hebergements' | 'chambres' | 'reservations' | 'factures' | 'notifications' | 'colocation' | 'maintenance';

interface ServiceState {
  key: string;
  label: string;
  code: string;
  port: number;
  path: string;
  section: DashSection;
  icon: string;
  state: 'loading' | 'up' | 'down';
  count: number;
}

interface DashboardStat {
  label: string;
  hint: string;
  value: number;
  suffix?: string;
  tone: string;
  icon: string;
  section: DashSection;
  state: 'loading' | 'up' | 'down';
}

interface ChartMetric {
  label: string;
  count: number;
  percent: number;
  color: string;
}

const ICONS = {
  home: 'M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6',
  calendar: 'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4',
  receipt: 'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6M9 16h3',
  bell: 'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0',
  users: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6',
  wrench: 'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z',
};

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [CommonModule],
  template: `
  <section class="db">
    <!-- ============ Bandeau d'accueil ============ -->
    <div class="hero">
      <div class="hero-aurora" aria-hidden="true"><span class="a1"></span><span class="a2"></span><span class="a3"></span></div>
      <div class="hero-grid" aria-hidden="true"></div>

      <div class="hero-text">
        <span class="chip"><i></i>{{today}}</span>
        <h2>{{greeting}}, <em>{{auth.username}}</em></h2>
        <p>Retrouvez vos séjours, vos colocations et vos réservations au même endroit. Prenez le temps de vous ressourcer.</p>
        <div class="hero-actions">
          <button class="btn light" *ngIf="canAccessSection(auth.roles, 'hebergements')" (click)="go('hebergements')">
            <svg viewBox="0 0 24 24"><path [attr.d]="icons.home"/></svg>Découvrir les hébergements
          </button>
          <button class="btn glass" (click)="go('notifications')">
            <svg viewBox="0 0 24 24"><path [attr.d]="icons.bell"/></svg>
            {{unread ? unread + ' non lue' + (unread > 1 ? 's' : '') : 'Mes notifications'}}
          </button>
        </div>
      </div>

      <div class="hero-side" aria-hidden="true">
        <div class="glass-card ring-card">
          <svg class="ring" viewBox="0 0 120 120">
            <circle cx="60" cy="60" r="50" class="ring-bg"/>
            <circle cx="60" cy="60" r="50" class="ring-fg" [attr.stroke-dasharray]="ringDash"/>
          </svg>
          <div class="ring-val"><b>{{ringPrimary}}<small>/{{ringTotal}}</small></b><span>{{ringLabel}}</span></div>
          <div class="ring-legend"><b>{{ringTitle}}</b><small>{{ringCaption}}</small></div>
        </div>
      </div>
    </div>

    <!-- ============ Chiffres clés ============ -->
    <div class="kpis">
      <button *ngFor="let s of dashboardStats; let i = index" class="kpi" [attr.data-tone]="s.tone" [style.animation-delay.ms]="i * 60" (click)="go(s.section)">
        <span class="kpi-top">
          <span class="kpi-ico"><svg viewBox="0 0 24 24"><path [attr.d]="s.icon"/></svg></span>
          <span class="metric-tag">{{s.state==='up' ? 'Données réelles' : s.state==='down' ? 'Indisponible' : 'Chargement'}}</span>
        </span>
        <strong *ngIf="s.state!=='loading'; else skel">{{s.state==='up' ? (s.value | number:'1.0-2') : '—'}}<small *ngIf="s.suffix">{{s.suffix}}</small></strong>
        <ng-template #skel><i class="skel"></i></ng-template>
        <span class="kpi-label">{{s.label}}</span>
        <span class="kpi-hint">{{s.state==='down' ? 'Données temporairement indisponibles' : s.hint}}<svg viewBox="0 0 24 24"><path d="M7 17 17 7M9 7h8v8"/></svg></span>
      </button>
    </div>

    <div class="analytics-grid">
      <section class="card analytics-card" *ngIf="canAccessSection(auth.roles, 'reservations')">
        <div class="card-head">
          <div><h3>Réservations par statut</h3><p>Vue réelle de vos séjours</p></div>
          <button class="link" (click)="go('reservations')">Voir les réservations</button>
        </div>
        <ng-container *ngIf="reservationState === 'up'; else reservationChartUnavailable">
          <div class="chart-total"><strong>{{reservationData.length}}</strong><span>réservations au total</span></div>
          <div class="metric-bars">
            <div class="metric-row" *ngFor="let metric of reservationStatusMetrics">
              <div><span>{{metric.label}}</span><b>{{metric.count}}</b></div>
              <div class="metric-track"><span [style.width.%]="metric.percent" [style.background]="metric.color"></span></div>
            </div>
          </div>
          <p class="chart-note">Montant confirmé : <strong>{{confirmedRevenue | number:'1.0-2'}} DT</strong></p>
        </ng-container>
        <ng-template #reservationChartUnavailable><div class="analytics-empty">{{reservationState === 'loading' ? 'Chargement des réservations…' : 'Statistiques indisponibles pour le moment.'}}</div></ng-template>
      </section>

      <section class="card analytics-card" *ngIf="canAccessSection(auth.roles, 'hebergements')">
        <div class="card-head">
          <div><h3>Annonces par destination</h3><p>{{activeAccommodationCount}} hébergement(s) actif(s)</p></div>
          <button class="link" (click)="go('hebergements')">Voir les annonces</button>
        </div>
        <ng-container *ngIf="accommodationState === 'up'; else accommodationChartUnavailable">
          <div class="metric-bars">
            <div class="metric-row" *ngFor="let metric of accommodationCityMetrics">
              <div><span>{{metric.label}}</span><b>{{metric.count}}</b></div>
              <div class="metric-track"><span [style.width.%]="metric.percent" [style.background]="metric.color"></span></div>
            </div>
            <div class="analytics-empty" *ngIf="!accommodationCityMetrics.length">Aucune annonce enregistrée.</div>
          </div>
        </ng-container>
        <ng-template #accommodationChartUnavailable><div class="analytics-empty">{{accommodationState === 'loading' ? 'Chargement des annonces…' : 'Statistiques indisponibles pour le moment.'}}</div></ng-template>
      </section>

      <section class="card analytics-card" *ngIf="canAccessSection(auth.roles, 'chambres')">
        <div class="card-head">
          <div><h3>État des chambres</h3><p>Disponibilité et maintenance</p></div>
          <button class="link" (click)="go('chambres')">Gérer les chambres</button>
        </div>
        <ng-container *ngIf="roomsState === 'up'; else roomChartUnavailable">
          <div class="chart-total"><strong>{{roomData.length}}</strong><span>chambres suivies</span></div>
          <div class="metric-bars">
            <div class="metric-row" *ngFor="let metric of roomStatusMetrics">
              <div><span>{{metric.label}}</span><b>{{metric.count}}</b></div>
              <div class="metric-track"><span [style.width.%]="metric.percent" [style.background]="metric.color"></span></div>
            </div>
          </div>
        </ng-container>
        <ng-template #roomChartUnavailable><div class="analytics-empty">{{roomsState === 'loading' ? 'Chargement des chambres…' : 'Statistiques indisponibles pour le moment.'}}</div></ng-template>
      </section>
    </div>

    <!-- ============ Hébergements ============ -->
    <div class="card" *ngIf="canAccessSection(auth.roles, 'hebergements') && stays.length">
      <div class="card-head">
        <div><h3>Maisons d'hôtes à découvrir</h3><p>Des lieux calmes pour votre prochain séjour</p></div>
        <button class="link" (click)="go('hebergements')">Voir tout <svg viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg></button>
      </div>
      <div class="stays">
        <article *ngFor="let a of stays; let i = index" class="stay" (click)="go('hebergements')">
          <div class="stay-img" [attr.data-v]="i % 4">
            <img [src]="photoFor(a.city)" [alt]="'Hébergement à ' + (a.city || 'Tunisie')" loading="lazy">
            <span class="tag">{{a.type ? label(a.type) : 'Séjour'}}</span>
          </div>
          <div class="stay-body">
            <b>{{a.name}}</b>
            <small><svg viewBox="0 0 24 24"><path d="M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11Z"/><circle cx="12" cy="10" r="2.5"/></svg>{{a.city || 'Tunisie'}}</small>
            <span class="stay-price" *ngIf="a.pricePerNight"><b>{{a.pricePerNight}} TND</b> / nuit</span>
          </div>
        </article>
      </div>
    </div>
  </section>`,
  styles: [`
  :host{display:block}
  svg{width:20px;height:20px;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round;flex-shrink:0}
  button{font:inherit}
  .db{display:flex;flex-direction:column;gap:22px}

  /* ---- Hero ---- */
  .hero{position:relative;isolation:isolate;overflow:hidden;display:grid;grid-template-columns:minmax(0,1.5fr) minmax(280px,1fr);gap:28px;align-items:center;
    padding:36px 40px;border-radius:26px;color:#fff;background:radial-gradient(120% 120% at 0% 0%,#3a1d55 0%,#1b0f29 65%);box-shadow:0 24px 50px #1b0f2933;animation:rise .5s ease both}
  .hero-aurora{position:absolute;inset:0;z-index:-2;filter:blur(60px);opacity:.8}
  .hero-aurora span{position:absolute;border-radius:50%;animation:drift 18s ease-in-out infinite alternate}
  .hero-aurora .a1{width:380px;height:380px;left:-100px;top:-160px;background:#7a3f9e}
  .hero-aurora .a2{width:360px;height:360px;right:-80px;top:-60px;background:#2a9d9f;animation-duration:22s}
  .hero-aurora .a3{width:300px;height:300px;left:40%;bottom:-220px;background:#b85fa8;animation-duration:26s}
  .hero-grid{position:absolute;inset:0;z-index:-1;background-image:linear-gradient(#ffffff0c 1px,transparent 1px),linear-gradient(90deg,#ffffff0c 1px,transparent 1px);background-size:40px 40px;
    -webkit-mask-image:radial-gradient(ellipse 70% 90% at 70% 50%,#000 20%,transparent 75%);mask-image:radial-gradient(ellipse 70% 90% at 70% 50%,#000 20%,transparent 75%)}
  .chip{display:inline-flex;align-items:center;gap:8px;padding:6px 13px 6px 11px;border-radius:999px;font-size:12px;font-weight:600;color:#ffffffd9;background:#ffffff14;border:1px solid #ffffff24;text-transform:capitalize}
  .chip i{width:7px;height:7px;border-radius:50%;background:#5fd0cd;box-shadow:0 0 0 4px #5fd0cd33}
  .hero h2{margin:18px 0 10px;font-size:clamp(28px,2.6vw,38px);line-height:1.12;font-weight:800;letter-spacing:-.035em}
  .hero h2 em{font-style:normal;text-transform:capitalize;background:linear-gradient(90deg,#f3c9ff,#5fd0cd);-webkit-background-clip:text;background-clip:text;color:transparent}
  .hero p{margin:0;max-width:540px;color:#ffffffad;font-size:15px;line-height:1.65}
  .hero-actions{display:flex;gap:10px;flex-wrap:wrap;margin-top:24px}
  .btn{display:inline-flex;align-items:center;gap:9px;height:46px;padding:0 18px;border-radius:12px;font-size:14px;font-weight:700;cursor:pointer;border:0;transition:transform .15s,background .15s,box-shadow .15s}
  .btn svg{width:18px;height:18px}
  .btn:hover{transform:translateY(-1px)}
  .btn.light{background:#fff;color:#4a2766;box-shadow:0 10px 24px #0000004d}
  .btn.glass{background:#ffffff14;color:#fff;border:1px solid #ffffff2e;backdrop-filter:blur(8px)}
  .btn.glass:hover{background:#ffffff24}
  .hero-side{display:flex;flex-direction:column;gap:12px;align-items:flex-end}
  .glass-card{background:linear-gradient(160deg,#ffffff22,#ffffff0a);border:1px solid #ffffff2b;backdrop-filter:blur(14px);border-radius:20px;box-shadow:0 20px 40px #00000033}
  .ring-card{position:relative;display:flex;align-items:center;gap:18px;padding:18px 22px 18px 18px;width:min(100%,320px);animation:float 7s ease-in-out infinite}
  .ring{width:92px;height:92px;transform:rotate(-90deg)}
  .ring circle{fill:none;stroke-width:11}
  .ring-bg{stroke:#ffffff1f}
  .ring-fg{stroke:#5fd0cd;stroke-linecap:round;transition:stroke-dasharray .8s ease}
  .ring-val{position:absolute;left:18px;width:92px;text-align:center}
  .ring-val b{display:block;font-size:24px;font-weight:800;line-height:1}
  .ring-val b small{font-size:13px;color:#ffffffa6}
  .ring-val span{font-size:11px;color:#ffffffa6}
  .ring-legend b{display:block;font-size:15px}
  .ring-legend small{display:block;font-size:12.5px;color:#ffffffad;margin-top:2px}
  .mini-toast{display:flex;align-items:center;gap:12px;padding:12px 16px 12px 12px;width:min(100%,300px);background:#ffffffee;color:#17111f;animation:float 6s ease-in-out -2s infinite}
  .mt-ico{width:36px;height:36px;border-radius:11px;display:grid;place-items:center;background:#e3f6f5;color:#2a9d9f}
  .mt-ico svg{width:18px;height:18px}
  .mini-toast b{display:block;font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:210px}
  .mini-toast small{display:block;font-size:11.5px;color:#8d859a}

  /* ---- KPI ---- */
  .kpis{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}
  .kpi{--c:#4a2766;--s:#f3ecf8;position:relative;overflow:hidden;display:flex;flex-direction:column;align-items:flex-start;gap:2px;padding:20px;text-align:left;cursor:pointer;color:var(--ink);
    background:#fff;border:1px solid var(--line);border-radius:20px;box-shadow:0 1px 2px #17111f08,0 8px 24px #4a27660a;transition:transform .2s,box-shadow .2s,border-color .2s;animation:rise .5s ease both}
  .kpi::after{content:'';position:absolute;right:-40px;top:-40px;width:130px;height:130px;border-radius:50%;background:var(--s);opacity:.7;transition:transform .3s}
  .kpi:hover{transform:translateY(-3px);border-color:#ddd2e8;box-shadow:0 18px 36px #4a276617}
  .kpi:hover::after{transform:scale(1.15)}
  .kpi[data-tone=turq]{--c:#2a9d9f;--s:#e3f4f4}
  .kpi[data-tone=orchid]{--c:#9b5fb0;--s:#f6eafa}
  .kpi[data-tone=amber]{--c:#d9851a;--s:#fdf1df}
  .kpi[data-tone=rose]{--c:#d64f6f;--s:#fde9ee}
  .kpi[data-tone=blue]{--c:#3f6fd1;--s:#e8effc}
  .kpi-top{position:relative;z-index:1;display:flex;justify-content:space-between;align-items:center;width:100%;margin-bottom:14px}
  .kpi-ico{width:46px;height:46px;border-radius:14px;display:grid;place-items:center;background:var(--c);color:#fff;box-shadow:0 8px 18px color-mix(in srgb,var(--c) 35%,transparent)}
  .kpi-ico svg{width:21px;height:21px}
  .metric-tag{padding:5px 9px;border-radius:999px;background:var(--s);color:var(--c);font-size:10px;font-weight:800;white-space:nowrap}
  .kpi-state{display:inline-flex;align-items:center;gap:6px;font-size:11px;font-weight:700;padding:4px 9px;border-radius:999px;background:#f3f1f6;color:#8d859a}
  .kpi-state i{width:6px;height:6px;border-radius:50%;background:currentColor}
  .kpi-state[data-state=up]{background:#e3f4f4;color:#1f7d7f}
  .kpi-state[data-state=down]{background:#fdecef;color:#b0284f}
  .kpi strong{position:relative;font-size:34px;line-height:1.1;font-weight:800;letter-spacing:-.03em}
  .kpi strong small{margin-left:5px;color:var(--text-soft);font-size:13px;font-weight:700;letter-spacing:0}
  .kpi-label{position:relative;font-size:14px;font-weight:700;color:var(--ink)}
  .kpi-hint{position:relative;display:flex;align-items:center;justify-content:space-between;gap:8px;width:100%;margin-top:10px;padding-top:12px;border-top:1px solid var(--line);font-size:12.5px;color:var(--text-soft)}
  .kpi-hint svg{width:16px;height:16px;color:var(--c);transition:transform .2s}
  .kpi:hover .kpi-hint svg{transform:translate(2px,-2px)}
  .skel{display:block;width:56px;height:36px;border-radius:10px;background:linear-gradient(90deg,#f1ecf5 25%,#faf8fc 50%,#f1ecf5 75%);background-size:200% 100%;animation:shimmer 1.2s infinite}

  /* ---- Cartes ---- */
  .cols{display:grid;grid-template-columns:1fr;gap:22px}
  .cols .services{display:grid;grid-template-columns:repeat(auto-fill,minmax(260px,1fr));gap:6px 14px}
  .card{background:#fff;border:1px solid var(--line);border-radius:22px;box-shadow:0 1px 2px #17111f08,0 8px 24px #4a27660a;padding:24px;animation:rise .55s ease both}
  .card-head{display:flex;justify-content:space-between;align-items:flex-start;gap:12px;margin-bottom:18px}
  .card h3{margin:0;font-size:17px;font-weight:800;letter-spacing:-.015em;color:var(--ink)}
  .card-head p{margin:4px 0 0;color:var(--text-soft);font-size:12.5px}
  .analytics-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:22px}
  .analytics-card{min-width:0}
  .analytics-card .link{font-size:12px}
  .chart-total{display:flex;align-items:baseline;gap:9px;margin:2px 0 17px}
  .chart-total strong{color:var(--violet);font-size:32px;font-weight:850;letter-spacing:-.04em}
  .chart-total span,.chart-note{color:var(--text-soft);font-size:12.5px}
  .metric-bars{display:grid;gap:16px}
  .metric-row>div:first-child{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:7px;color:var(--ink);font-size:13px}
  .metric-row b{color:var(--violet);font-size:13px}
  .metric-track{height:9px;overflow:hidden;border-radius:99px;background:#f0ecf4}
  .metric-track span{display:block;height:100%;min-width:0;border-radius:inherit;transition:width .5s ease}
  .chart-note{margin:17px 0 0;padding-top:12px;border-top:1px solid var(--line)}
  .chart-note strong{color:var(--violet)}
  .analytics-empty{padding:24px 12px;border:1px dashed var(--line);border-radius:15px;color:var(--text-soft);font-size:13px;text-align:center}
  .link{display:inline-flex;align-items:center;gap:3px;border:1px solid var(--line);background:#fff;color:var(--violet);font-weight:700;font-size:12.5px;height:34px;padding:0 10px 0 13px;border-radius:10px;cursor:pointer;white-space:nowrap;transition:background .15s,border-color .15s}
  .link svg{width:15px;height:15px}
  .link:hover{background:var(--orchid-soft);border-color:#e1d3ec}
  .icon-btn{width:34px;height:34px;border:1px solid var(--line);background:#fff;color:var(--violet);border-radius:10px;cursor:pointer;display:grid;place-items:center}
  .icon-btn svg{width:16px;height:16px}
  .icon-btn.spin svg{animation:spin 1s linear infinite}

  /* Fil des notifications */
  .timeline{list-style:none;margin:0;padding:0;position:relative}
  .timeline::before{content:'';position:absolute;left:21px;top:22px;bottom:22px;width:2px;background:linear-gradient(180deg,#ece7f1,#ece7f100)}
  .timeline li{--c:#4a2766;--s:#f0e7f8;position:relative;display:grid;grid-template-columns:auto 1fr;gap:14px;padding:12px 10px 12px 0;border-radius:14px;cursor:pointer;transition:background .15s}
  .timeline li:hover{background:#faf8fc}
  .timeline li[data-kind=reservation]{--c:#5d3380;--s:#efe6fb}
  .timeline li[data-kind=payment]{--c:#2a9d9f;--s:#e3f4f4}
  .timeline li[data-kind=maintenance]{--c:#d9851a;--s:#fdf1df}
  .timeline li[data-kind=colocation]{--c:#9b5fb0;--s:#f6eafa}
  .timeline li[data-kind=system]{--c:#6f6280;--s:#f1eef4}
  .tl-ico{position:relative;z-index:1;width:44px;height:44px;border-radius:14px;display:grid;place-items:center;background:var(--s);color:var(--c);box-shadow:0 0 0 4px #fff}
  .tl-ico svg{width:19px;height:19px}
  .timeline li.unread .tl-ico::after{content:'';position:absolute;top:-3px;right:-3px;width:11px;height:11px;border-radius:50%;background:#e2557f;border:2px solid #fff}
  .tl-body{min-width:0}
  .tl-row{display:flex;justify-content:space-between;align-items:baseline;gap:10px}
  .tl-row b{font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .timeline li:not(.unread) .tl-row b{font-weight:600;color:#3d3548}
  .tl-row time{flex-shrink:0;font-size:11.5px;color:var(--text-soft)}
  .tl-body small{display:block;margin-top:2px;color:var(--text-soft);font-size:12.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .tl-tag{display:inline-block;margin-top:7px;font-size:10.5px;font-weight:700;letter-spacing:.3px;padding:3px 8px;border-radius:6px;background:var(--s);color:var(--c)}

  /* Services */
  .health{display:flex;align-items:center;gap:12px;margin-bottom:14px;padding:12px 14px;border-radius:14px;background:#faf9fc;border:1px solid var(--line)}
  .health-bar{flex:1;height:8px;border-radius:8px;background:#ece7f1;overflow:hidden}
  .health-bar span{display:block;height:100%;border-radius:8px;background:linear-gradient(90deg,#2a9d9f,#5fd0cd);transition:width .6s ease}
  .health small{font-size:12.5px;color:var(--text-soft);white-space:nowrap}
  .health small b{color:var(--ink)}
  .services{list-style:none;margin:0;padding:0;display:flex;flex-direction:column;gap:2px}
  .services li{display:grid;grid-template-columns:auto 1fr auto;gap:12px;align-items:center;padding:10px;border-radius:12px;cursor:pointer;transition:background .15s}
  .services li:hover{background:#faf8fc}
  .svc-ico{width:36px;height:36px;border-radius:11px;display:grid;place-items:center;background:#f3ecf8;color:#4a2766}
  .services li[data-state=up] .svc-ico{background:#e3f4f4;color:#2a9d9f}
  .svc-ico svg{width:17px;height:17px}
  .svc-name b{display:block;font-size:13.5px}
  .svc-name small{color:var(--text-soft);font-size:11.5px}
  .status{display:inline-flex;align-items:center;gap:6px;font-size:11.5px;font-weight:700;padding:4px 10px;border-radius:999px;background:#f3f1f6;color:#8d859a}
  .status i{width:7px;height:7px;border-radius:50%;background:currentColor}
  .status[data-state=up]{background:#e3f4f4;color:#1f7d7f}
  .status[data-state=up] i{box-shadow:0 0 0 3px #2a9d9f33;animation:pulse 2s infinite}
  .status[data-state=down]{background:#fdecef;color:#b0284f}

  .empty-state{display:flex;flex-direction:column;align-items:center;gap:6px;padding:34px 10px;text-align:center}
  .empty-state span{width:56px;height:56px;border-radius:18px;display:grid;place-items:center;background:#f3ecf8;color:#9b5fb0;margin-bottom:6px}
  .empty-state span svg{width:24px;height:24px}
  .empty-state b{font-size:14.5px}
  .empty-state small{font-size:12.5px;color:var(--text-soft)}

  /* Hébergements */
  .stays{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:16px}
  .stay{border:1px solid var(--line);border-radius:18px;overflow:hidden;cursor:pointer;background:#fff;transition:transform .2s,box-shadow .2s}
  .stay:hover{transform:translateY(-4px);box-shadow:0 18px 34px #4a27661a}
  .stay-img{--sky1:#6b3a8e;--sky2:#f2a07b;--hill:#3a1d55;--sea:#2a9d9f;position:relative;height:132px;overflow:hidden;background:linear-gradient(180deg,var(--sky1),var(--sky2))}
  .stay-img[data-v="1"]{--sky1:#2a6f9f;--sky2:#9fe0dc;--hill:#1d4f5e;--sea:#2a9d9f}
  .stay-img[data-v="2"]{--sky1:#9b5fb0;--sky2:#ffd0a8;--hill:#5d3380;--sea:#5fb8c9}
  .stay-img[data-v="3"]{--sky1:#1b0f29;--sky2:#7a3f9e;--hill:#2a1840;--sea:#3a7f9a}
  .stay-img img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;transition:transform .5s ease}
  .stay:hover .stay-img img{transform:scale(1.06)}
  .stay-img::after{position:absolute;inset:45% 0 0;background:linear-gradient(transparent,#21152b66);content:'';pointer-events:none}
  .sun{position:absolute;right:26%;top:34px;width:42px;height:42px;border-radius:50%;background:#fff3d6;box-shadow:0 0 40px #ffe1a6}
  .hill{position:absolute;left:-10%;bottom:28px;width:75%;height:70px;border-radius:50% 60% 0 0;background:var(--hill);opacity:.9}
  .sea{position:absolute;left:0;right:0;bottom:0;height:36px;background:linear-gradient(180deg,var(--sea),color-mix(in srgb,var(--sea) 60%,#000))}
  .stay .tag{position:absolute;z-index:1;left:12px;top:12px;padding:5px 10px;border-radius:999px;font-size:11px;font-weight:700;background:#ffffffeb;color:#4a2766}
  .stay-body{padding:14px 16px 16px}
  .stay-body>b{display:block;font-size:15px;font-weight:800;letter-spacing:-.01em;color:var(--ink)}
  .stay-body small{display:flex;align-items:center;gap:4px;color:var(--text-soft);font-size:12.5px;margin:4px 0 10px}
  .stay-body small svg{width:14px;height:14px}
  .stay-price{font-size:12.5px;color:var(--text-soft)}
  .stay-price b{font-size:15px;color:#4a2766}

  @keyframes rise{from{opacity:0;transform:translateY(8px)}to{opacity:1;transform:none}}
  @keyframes drift{to{transform:translate(50px,30px) scale(1.15)}}
  @keyframes float{50%{translate:0 -8px}}
  @keyframes spin{to{transform:rotate(360deg)}}
  @keyframes shimmer{to{background-position:-200% 0}}
  @keyframes pulse{50%{box-shadow:0 0 0 6px #2a9d9f00}}
  @media(min-width:1700px){.kpis{grid-template-columns:repeat(6,minmax(0,1fr))}}
  @media(max-width:1150px){.cols,.analytics-grid{grid-template-columns:1fr}}
  @media(max-width:760px){.kpis{grid-template-columns:repeat(2,minmax(0,1fr))}}
  @media(max-width:430px){.kpis{grid-template-columns:1fr}}
  @media(max-width:980px){.hero{grid-template-columns:1fr}.hero-side{display:none}}
  @media(max-width:560px){.hero{padding:26px 22px;border-radius:22px}.btn{flex:1;justify-content:center}}
  @media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
  `],
})
export class DashboardComponent implements OnChanges, OnInit {
  /** Demande à l'application d'ouvrir une rubrique du menu. */
  @Output() navigate = new EventEmitter<DashSection>();
  /** Nombre de notifications non lues, pour le badge du menu. */
  @Output() unreadChange = new EventEmitter<number>();
  @Input() refreshTrigger = 0;

  readonly icons = ICONS;
  readonly kindMeta = KIND_META;

  services: ServiceState[] = [
    this.svc('accommodation', 'Hébergements', 'MS1 Accommodation', SERVICE_PORTS.accommodation, '/api/accommodations', 'hebergements', ICONS.home),
    this.svc('reservation', 'Réservations', 'MS2 Reservation', SERVICE_PORTS.reservation, '/api/reservations', 'reservations', ICONS.calendar),
    this.svc('maintenance', 'Maintenance', 'MS3 Maintenance', SERVICE_PORTS.maintenance, '/api/maintenances', 'maintenance', ICONS.wrench),
    this.svc('colocation', 'Colocation', 'MS4 Colocation', SERVICE_PORTS.colocation, '/api/v1/shared-stays', 'colocation', ICONS.users),
    this.svc('facturation', 'Factures', 'MS5 Facturation', SERVICE_PORTS.facturation, '/api/invoices', 'factures', ICONS.receipt),
    this.svc('notification', 'Notifications', 'MS6 Notification', SERVICE_PORTS.notification, '/api/notifications', 'notifications', ICONS.bell),
  ];

  latest: AppNotification[] = [];
  stays: Accommodation[] = [];
  reservationData: Reservation[] = [];
  accommodationData: Accommodation[] = [];
  roomData: Room[] = [];
  roomsState: 'loading' | 'up' | 'down' | 'unavailable' = 'loading';
  unread = 0;
  refreshing = false;

  constructor(public auth: AuthService, private api: ApiService) {}

  ngOnInit(): void { void this.load(); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['refreshTrigger'] && !changes['refreshTrigger'].firstChange) void this.load();
  }

  get reservationState(): ServiceState['state'] { return this.byKey('reservation').state; }
  get accommodationState(): ServiceState['state'] { return this.byKey('accommodation').state; }

  get ringDash(): string {
    const c = 2 * Math.PI * 50;
    const total = this.canAccessSection(this.auth.roles, 'reservations') ? this.reservationData.length : this.roomData.length;
    const complete = this.canAccessSection(this.auth.roles, 'reservations') ? this.confirmedReservationCount : this.availableRoomCount;
    const part = total ? complete / total : 0;
    return `${(c * part).toFixed(1)} ${c.toFixed(1)}`;
  }

  get ringPrimary(): number {
    return this.canAccessSection(this.auth.roles, 'reservations')
      ? this.confirmedReservationCount
      : this.availableRoomCount;
  }

  get ringTotal(): number {
    return this.canAccessSection(this.auth.roles, 'reservations') ? this.reservationData.length : this.roomData.length;
  }

  get ringLabel(): string {
    return this.canAccessSection(this.auth.roles, 'reservations') ? 'confirmées' : 'disponibles';
  }

  get ringTitle(): string {
    return this.canAccessSection(this.auth.roles, 'reservations') ? 'Réservations' : 'Chambres';
  }

  get ringCaption(): string {
    return this.canAccessSection(this.auth.roles, 'reservations')
      ? `${this.pendingReservationCount} en attente · ${this.cancelledReservationCount} annulée(s)`
      : `${this.maintenanceRoomCount} en maintenance`;
  }

  get visibleServices(): ServiceState[] {
    return this.services.filter(service => hasRoleAccess(this.auth.roles, service.section));
  }

  get dashboardStats(): DashboardStat[] {
    const stats: DashboardStat[] = [];
    if (this.canAccessSection(this.auth.roles, 'reservations')) {
      const state = this.reservationState;
      stats.push(
        { label: 'Réservations', hint: 'Séjours enregistrés', value: this.reservationData.length, tone: 'turq', icon: ICONS.calendar, section: 'reservations', state },
        { label: 'En attente', hint: 'À confirmer ou traiter', value: this.pendingReservationCount, tone: 'amber', icon: ICONS.calendar, section: 'reservations', state },
        { label: 'Confirmées', hint: 'Séjours confirmés', value: this.confirmedReservationCount, tone: 'orchid', icon: ICONS.calendar, section: 'reservations', state },
      );
    }

    if (this.canAccessSection(this.auth.roles, 'hebergements')) {
      stats.push({
        label: 'Annonces actives',
        hint: 'Hébergements publiés',
        value: this.activeAccommodationCount,
        tone: 'violet',
        icon: ICONS.home,
        section: 'hebergements',
        state: this.accommodationState,
      });
    }

    if (this.canAccessSection(this.auth.roles, 'chambres')) {
      const state = this.roomsState === 'unavailable' ? 'down' : this.roomsState;
      if (!this.canAccessSection(this.auth.roles, 'reservations')) {
        stats.push(
          { label: 'Chambres suivies', hint: 'Parc opérationnel', value: this.roomData.length, tone: 'violet', icon: ICONS.home, section: 'chambres', state },
          { label: 'Disponibles', hint: 'Prêtes à accueillir', value: this.availableRoomCount, tone: 'turq', icon: ICONS.home, section: 'chambres', state },
        );
      }
      stats.push({ label: 'En maintenance', hint: 'Chambres à intervenir', value: this.maintenanceRoomCount, tone: 'rose', icon: ICONS.wrench, section: 'chambres', state });
    }

    if (stats.length < 6 && this.canAccessSection(this.auth.roles, 'factures')) {
      const service = this.byKey('facturation');
      stats.push({ label: 'Factures', hint: 'Dossiers de facturation', value: service.count, tone: 'blue', icon: ICONS.receipt, section: 'factures', state: service.state });
    }
    if (stats.length < 6 && this.canAccessSection(this.auth.roles, 'maintenance')) {
      const service = this.byKey('maintenance');
      stats.push({ label: 'Interventions', hint: 'Demandes de maintenance', value: service.count, tone: 'rose', icon: ICONS.wrench, section: 'maintenance', state: service.state });
    }
    if (stats.length < 6 && this.canAccessSection(this.auth.roles, 'colocation')) {
      const service = this.byKey('colocation');
      stats.push({ label: 'Colocations', hint: 'Séjours partagés', value: service.count, tone: 'orchid', icon: ICONS.users, section: 'colocation', state: service.state });
    }
    if (stats.length < 6 && this.canAccessSection(this.auth.roles, 'notifications')) {
      stats.push({ label: 'Notifications', hint: 'Messages non lus', value: this.unread, tone: 'amber', icon: ICONS.bell, section: 'notifications', state: this.byKey('notification').state });
    }
    return stats.slice(0, 6);
  }

  get pendingReservationCount(): number {
    return this.reservationData.filter(reservation => reservation.status === 'PENDING').length;
  }

  get confirmedReservationCount(): number {
    return this.reservationData.filter(reservation => reservation.status === 'CONFIRMED').length;
  }

  get cancelledReservationCount(): number {
    return this.reservationData.filter(reservation => reservation.status === 'CANCELLED').length;
  }

  get confirmedRevenue(): number {
    return this.reservationData
      .filter(reservation => reservation.status === 'CONFIRMED')
      .reduce((total, reservation) => total + (Number(reservation.totalAmount) || 0), 0);
  }

  get activeAccommodationCount(): number {
    return this.accommodationData.filter(accommodation => !accommodation.status || accommodation.status.toUpperCase() === 'ACTIVE').length;
  }

  get availableRoomCount(): number {
    return this.roomData.filter(room => room.status === 'DISPONIBLE').length;
  }

  get maintenanceRoomCount(): number {
    return this.roomData.filter(room => room.status === 'EN_MAINTENANCE').length;
  }

  get reservationStatusMetrics(): ChartMetric[] {
    const total = this.reservationData.length;
    return [
      { label: 'En attente', count: this.pendingReservationCount, percent: this.metricPercent(this.pendingReservationCount, total), color: '#d9851a' },
      { label: 'Confirmées', count: this.confirmedReservationCount, percent: this.metricPercent(this.confirmedReservationCount, total), color: '#2a9d9f' },
      { label: 'Annulées', count: this.cancelledReservationCount, percent: this.metricPercent(this.cancelledReservationCount, total), color: '#d64f6f' },
    ];
  }

  get accommodationCityMetrics(): ChartMetric[] {
    const counts = new Map<string, number>();
    this.accommodationData
      .filter(accommodation => !accommodation.status || accommodation.status.toUpperCase() === 'ACTIVE')
      .forEach(accommodation => {
        const city = accommodation.city?.trim() || 'Autre destination';
        counts.set(city, (counts.get(city) ?? 0) + 1);
      });
    const entries = [...counts.entries()].sort((a, b) => b[1] - a[1]).slice(0, 5);
    const max = Math.max(1, ...entries.map(([, count]) => count));
    const colors = ['#4a2766', '#2a9d9f', '#9b5fb0', '#3f6fd1', '#d9851a'];
    return entries.map(([label, count], index) => ({
      label,
      count,
      percent: this.metricPercent(count, max),
      color: colors[index],
    }));
  }

  get roomStatusMetrics(): ChartMetric[] {
    const total = this.roomData.length;
    const statuses = [
      { label: 'Disponibles', status: 'DISPONIBLE', color: '#2a9d9f' },
      { label: 'Occupées', status: 'OCCUPEE', color: '#4a2766' },
      { label: 'En maintenance', status: 'EN_MAINTENANCE', color: '#d9851a' },
      { label: 'Hors service', status: 'HORS_SERVICE', color: '#d64f6f' },
      { label: 'Partagées', status: 'PARTAGEE', color: '#9b5fb0' },
    ];
    return statuses.map(item => {
      const count = this.roomData.filter(room => room.status === item.status).length;
      return { label: item.label, count, percent: this.metricPercent(count, total), color: item.color };
    }).filter(metric => metric.count > 0);
  }

  photoFor(city?: string | null): string {
    return destinationPhotoUrl(city, 700);
  }

  private metricPercent(value: number, total: number): number {
    return total ? Math.round(value / total * 100) : 0;
  }

  canAccessSection(roles: readonly string[], section: DashSection): boolean {
    return hasRoleAccess(roles, section);
  }

  get greeting(): string {
    const h = new Date().getHours();
    return h < 5 ? 'Bonsoir' : h < 18 ? 'Bonjour' : 'Bonsoir';
  }

  get today(): string {
    return new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  }

  kind(n: AppNotification) { return notificationKind(n); }
  relative(iso: string): string { return relativeTime(iso); }
  label(v: string): string { return v.replace(/_/g, ' ').toLowerCase().replace(/^\w/, c => c.toUpperCase()); }
  go(section: DashSection): void { this.navigate.emit(section); }

  /** Interroge chaque microservice séparément : un service arrêté n'empêche pas d'afficher les autres. */
  async load(): Promise<void> {
    this.refreshing = true;
    const visibleServices = this.visibleServices;
    visibleServices.forEach(s => s.state = 'loading');
    this.reservationData = [];
    this.accommodationData = [];
    this.roomData = [];
    this.stays = [];
    const hasRoomAccess = this.canAccessSection(this.auth.roles, 'chambres');
    this.roomsState = hasRoomAccess ? 'loading' : 'unavailable';
    try { await this.auth.refresh(); } catch { /* le jeton sera rafraîchi au prochain appel */ }

    const serviceRequests = visibleServices.map(async s => {
      try {
        let path = s.path;
        if (s.key === 'reservation' && !this.auth.hasRole('PROPRIETAIRE') && !this.auth.hasRole('ADMIN')) {
          if (!this.auth.subject) {
            s.state = 'down';
            s.count = 0;
            return;
          }
          path = `${s.path}/user/${encodeURIComponent(this.auth.subject)}`;
        }

        const res = await this.api.get<unknown>(path);
        const list: unknown[] = Array.isArray(res) ? res : (res ? [res] : []);
        s.count = list.length;
        s.state = 'up';
        if (s.key === 'reservation') this.reservationData = list as Reservation[];
        if (s.key === 'accommodation') {
          this.accommodationData = list as Accommodation[];
          this.stays = this.accommodationData.slice(0, 4);
        }
        if (s.key === 'notification') {
          const notifications = list as AppNotification[];
          const sorted = [...notifications].sort((a, b) => b.createdAt.localeCompare(a.createdAt));
          this.latest = sorted.slice(0, 5);
          this.unread = notifications.filter(n => !n.readAt).length;
          this.unreadChange.emit(this.unread);
        }
      } catch {
        s.state = 'down';
        s.count = 0;
        if (s.key === 'reservation') this.reservationData = [];
        if (s.key === 'accommodation') this.accommodationData = [];
      }
    });

    const roomRequest = hasRoomAccess
      ? this.api.get<Room[]>('/api/rooms').then(rooms => {
          this.roomData = Array.isArray(rooms) ? rooms : [];
          this.roomsState = 'up';
        }).catch(() => {
          this.roomData = [];
          this.roomsState = 'down';
        })
      : Promise.resolve();

    await Promise.all([...serviceRequests, roomRequest]);
    this.refreshing = false;
  }

  private svc(key: string, label: string, code: string, port: number, path: string, section: DashSection, icon: string): ServiceState {
    return { key, label, code, port, path, section, icon, state: 'loading', count: 0 };
  }

  private byKey(key: string): ServiceState { return this.services.find(s => s.key === key)!; }
}
