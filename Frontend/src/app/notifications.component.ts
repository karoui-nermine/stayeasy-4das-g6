import { Component, EventEmitter, OnInit, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';

/** Notification telle que renvoyée par MS6 (GET /api/notifications). */
export interface AppNotification {
  id: number;
  eventId: string | null;
  recipientId: string;
  recipientEmail: string | null;
  /** CLIENT, PROPRIETAIRE ou TECHNICIEN : un même événement produit un message par rôle. */
  recipientRole?: string | null;
  sourceService: string | null;
  type: string;
  title: string;
  message: string;
  channel: string;
  status: 'PENDING' | 'SENT' | 'FAILED';
  createdAt: string;
  sentAt: string | null;
  readAt: string | null;
  retryCount: number;
  lastError: string | null;
}

type Filter = 'all' | 'unread' | 'failed';
export type Kind = 'reservation' | 'payment' | 'maintenance' | 'colocation' | 'system';

interface Group { label: string; items: AppNotification[]; }

/** Type visuel d'une notification, déduit de son type et du service source. */
export function notificationKind(n: AppNotification): Kind {
  const t = `${n.type ?? ''} ${n.sourceService ?? ''}`.toUpperCase();
  if (t.includes('RESERVATION')) return 'reservation';
  if (t.includes('PAYMENT') || t.includes('FACTURATION') || t.includes('INVOICE')) return 'payment';
  if (t.includes('MAINTENANCE')) return 'maintenance';
  if (t.includes('COLOCATION')) return 'colocation';
  return 'system';
}

/** Durée relative en français : « il y a 5 min », « hier »… */
export function relativeTime(iso: string): string {
  const diff = Math.round((Date.now() - new Date(iso).getTime()) / 1000);
  if (diff < 60) return "à l'instant";
  if (diff < 3600) return `il y a ${Math.floor(diff / 60)} min`;
  if (diff < 86_400) return `il y a ${Math.floor(diff / 3600)} h`;
  const days = Math.floor(diff / 86_400);
  if (days < 7) return days === 1 ? 'hier' : `il y a ${days} j`;
  return new Date(iso).toLocaleDateString('fr-FR', { day: 'numeric', month: 'short' });
}

export const KIND_META: Record<Kind, { label: string; icon: string }> = {
  reservation: { label: 'Réservation', icon: 'M7 3v2M17 3v2M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Zm4 9 2 2 4-4' },
  payment: { label: 'Paiement', icon: 'M3 7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7Zm0 3h18M7 15h4' },
  maintenance: { label: 'Maintenance', icon: 'M14.7 6.3a4 4 0 0 0-5.4 5.1L4 16.7V20h3.3l5.3-5.3a4 4 0 0 0 5.1-5.4l-2.4 2.4-2.4-.6-.6-2.4 2.4-2.4Z' },
  colocation: { label: 'Colocation', icon: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7 0a2.5 2.5 0 1 0 0-5M3 20a6 6 0 0 1 12 0M16 14a5 5 0 0 1 5 6' },
  system: { label: 'Système', icon: 'M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Zm4.3 12a2 2 0 0 0 3.4 0' },
};

@Component({
  selector: 'app-notifications',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
  <section class="nf">
    <!-- ============ Bandeau ============ -->
    <div class="hero">
      <div class="aurora" aria-hidden="true"><span class="a1"></span><span class="a2"></span></div>
      <div class="hero-text">
        <span class="chip"><i></i>MS6 · Espace {{auth.roleLabel}}</span>
        <h2>Centre de notifications</h2>
        <p>{{intro}}</p>
      </div>
      <div class="hero-kpis">
        <button class="hk" [class.on]="filter==='all'" (click)="setFilter('all')"><small>Total</small><b>{{items.length}}</b></button>
        <button class="hk" [class.on]="filter==='unread'" (click)="setFilter('unread')"><small>Non lues</small><b>{{unreadCount}}</b><i class="dot pink" *ngIf="unreadCount"></i></button>
        <button class="hk" [class.on]="filter==='failed'" (click)="setFilter('failed')"><small>En échec</small><b>{{failedCount}}</b></button>
        <div class="hk rate">
          <svg class="ring" viewBox="0 0 44 44"><circle cx="22" cy="22" r="18" class="rb"/><circle cx="22" cy="22" r="18" class="rf" [attr.stroke-dasharray]="rateDash"/></svg>
          <span><small>Taux d'envoi</small><b>{{deliveryRate}}%</b></span>
        </div>
      </div>
    </div>

    <!-- ============ Boîte de réception ============ -->
    <div class="inbox" [class.has-sel]="selected">
      <!-- Colonne liste -->
      <div class="list-col">
        <div class="toolbar">
          <div class="seg" role="tablist">
            <button *ngFor="let f of filters" role="tab" [attr.aria-selected]="filter===f.id" [class.on]="filter===f.id" (click)="setFilter(f.id)">
              {{f.label}}<span>{{countFor(f.id)}}</span>
            </button>
          </div>
          <div class="tb-actions">
            <button class="ibtn" (click)="markAllRead()" [disabled]="!unreadCount || busyAll" title="Tout marquer comme lu" aria-label="Tout marquer comme lu">
              <svg viewBox="0 0 24 24"><path d="m2 12 4 4 7-8m-2 8 1 0 8-9"/></svg>
            </button>
            <button class="ibtn" (click)="load()" [class.spin]="loading" title="Actualiser" aria-label="Actualiser">
              <svg viewBox="0 0 24 24"><path d="M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7"/></svg>
            </button>
          </div>
        </div>

        <label class="search">
          <svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
          <input type="search" placeholder="Rechercher par titre, message ou email…" [(ngModel)]="query" aria-label="Rechercher une notification">
        </label>

        <div class="kinds">
          <button [class.on]="!kind" (click)="kind=''">Tous</button>
          <ng-container *ngFor="let k of kinds">
            <button *ngIf="kindCount(k)" [class.on]="kind===k" [attr.data-kind]="k" (click)="kind = kind===k ? '' : k">
              <svg viewBox="0 0 24 24"><path [attr.d]="meta[k].icon"/></svg>{{meta[k].label}}<span>{{kindCount(k)}}</span>
            </button>
          </ng-container>
        </div>

        <p class="error" *ngIf="error"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 8v5m0 3v.5"/></svg>{{error}}</p>

        <div class="list" *ngIf="loading && !items.length">
          <div class="skel" *ngFor="let s of [1,2,3,4]"><i></i><span><b></b><em></em></span></div>
        </div>

        <div class="list" *ngIf="!loading || items.length">
          <ng-container *ngFor="let g of groups">
            <h3 class="day">{{g.label}}<span>{{g.items.length}}</span></h3>
            <button *ngFor="let n of g.items; trackBy: trackById" class="row"
                    [class.unread]="!n.readAt" [class.sel]="openId===n.id" [attr.data-kind]="kindOf(n)" (click)="toggle(n)">
              <span class="r-ico"><svg viewBox="0 0 24 24"><path [attr.d]="meta[kindOf(n)].icon"/></svg></span>
              <span class="r-body">
                <span class="r-line"><b>{{n.title}}</b><time [attr.datetime]="n.createdAt">{{relative(n.createdAt)}}</time></span>
                <small>{{n.message}}</small>
                <span class="r-tags">
                  <span class="tag kind">{{meta[kindOf(n)].label}}</span>
                  <span class="tag" [ngClass]="'st-' + n.status.toLowerCase()"><i></i>{{statusLabel(n.status)}}</span>
                  <span class="tag plain">{{n.channel === 'EMAIL' ? 'Email' : 'In-app'}}</span>
                </span>
              </span>
            </button>
          </ng-container>

          <div class="empty" *ngIf="!groups.length && !error && !loading">
            <span class="e-ico"><svg viewBox="0 0 24 24"><path [attr.d]="items.length ? 'M4 6h16M7 12h10M10 18h4' : 'm5 12 4 4L19 7'"/></svg></span>
            <b>{{items.length ? 'Aucun résultat' : 'Vous êtes à jour'}}</b>
            <small>{{items.length ? 'Aucune notification ne correspond à ces filtres.' : 'Aucune notification pour le moment.'}}</small>
            <button *ngIf="items.length" class="btn ghost" (click)="resetFilters()">Réinitialiser les filtres</button>
          </div>
        </div>
      </div>

      <!-- Colonne détail -->
      <aside class="detail-col">
        <ng-container *ngIf="selected as n; else noSel">
          <div class="d-head" [attr.data-kind]="kindOf(n)">
            <button class="ibtn close" (click)="openId=null" title="Fermer" aria-label="Fermer le détail"><svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6 6 18"/></svg></button>
            <span class="d-ico"><svg viewBox="0 0 24 24"><path [attr.d]="meta[kindOf(n)].icon"/></svg></span>
            <span class="tag kind">{{meta[kindOf(n)].label}}</span>
            <h3>{{n.title}}</h3>
            <small>{{n.createdAt | date:"EEEE d MMMM y 'à' HH:mm"}}</small>
          </div>

          <p class="d-msg">{{n.message}}</p>

          <!-- Parcours -->
          <h4 class="d-title">Parcours de la notification</h4>
          <ol class="steps">
            <li class="done"><i><svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg></i><span><b>Créée</b><small>{{n.createdAt | date:'dd/MM/yyyy HH:mm'}}</small></span></li>
            <li [class.done]="n.status==='SENT'" [class.fail]="n.status==='FAILED'">
              <i><svg viewBox="0 0 24 24"><path [attr.d]="n.status==='FAILED' ? 'M6 6l12 12M18 6 6 18' : 'm4 12 16-8-6 16-2-6-8-2Z'"/></svg></i>
              <span><b>{{n.status==='SENT' ? 'Envoyée' : n.status==='FAILED' ? 'Échec de l’envoi' : 'En attente d’envoi'}}</b>
              <small>{{n.sentAt ? (n.sentAt | date:'dd/MM/yyyy HH:mm') : (n.retryCount ? n.retryCount + ' relance(s)' : '—')}}</small></span>
            </li>
            <li [class.done]="n.readAt"><i><svg viewBox="0 0 24 24"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></svg></i>
              <span><b>{{n.readAt ? 'Lue' : 'Pas encore lue'}}</b><small>{{n.readAt ? (n.readAt | date:'dd/MM/yyyy HH:mm') : '—'}}</small></span></li>
          </ol>

          <p class="d-err" *ngIf="n.lastError"><b>Dernière erreur</b>{{n.lastError}}</p>

          <h4 class="d-title">Informations</h4>
          <dl class="meta">
            <div><dt>Destinataire</dt><dd>{{n.recipientEmail || n.recipientId}}</dd></div>
            <div><dt>Envoyée en tant que</dt><dd>{{roleName(n.recipientRole)}}</dd></div>
            <div><dt>Canal</dt><dd>{{n.channel === 'EMAIL' ? 'Email' : 'In-app'}}</dd></div>
            <div><dt>Service source</dt><dd>{{n.sourceService || '—'}}</dd></div>
            <div><dt>Type</dt><dd>{{n.type}}</dd></div>
            <div class="wide" *ngIf="n.eventId"><dt>Événement RabbitMQ</dt><dd><code>{{n.eventId}}</code></dd></div>
          </dl>

          <div class="d-actions">
            <button class="btn primary" *ngIf="!n.readAt" (click)="markRead(n)" [disabled]="busy.has(n.id)">
              <svg viewBox="0 0 24 24"><path d="m5 12 4 4L19 7"/></svg>Marquer comme lue
            </button>
            <button class="btn warn" *ngIf="n.status!=='SENT'" (click)="retry(n)" [disabled]="busy.has(n.id)">
              <svg viewBox="0 0 24 24"><path d="M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7"/></svg>Relancer l'envoi
            </button>
            <span class="d-ok" *ngIf="n.readAt && n.status==='SENT'"><svg viewBox="0 0 24 24"><path d="m5 12 4 4L19 7"/></svg>Envoyée et lue</span>
          </div>
        </ng-container>
        <ng-template #noSel>
          <div class="no-sel">
            <span class="ns-art" aria-hidden="true"><span></span><span></span><span></span></span>
            <b>Sélectionnez une notification</b>
            <small>Son contenu, son parcours (créée, envoyée, lue) et ses informations s'afficheront ici.</small>
          </div>
        </ng-template>
      </aside>
    </div>

    <div class="toast" *ngIf="toast" role="status"><svg viewBox="0 0 24 24"><path d="m5 12 4 4L19 7"/></svg>{{toast}}</div>
  </section>`,
  styles: [`
  :host{display:block}
  svg{width:20px;height:20px;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round;flex-shrink:0}
  button{font:inherit;color:inherit}
  .nf{display:flex;flex-direction:column;gap:20px}

  /* ---- Bandeau ---- */
  .hero{position:relative;isolation:isolate;overflow:hidden;display:flex;justify-content:space-between;align-items:center;gap:24px;flex-wrap:wrap;
    padding:28px 32px;border-radius:24px;color:#fff;background:radial-gradient(120% 140% at 0% 0%,#3a1d55 0%,#1b0f29 65%);box-shadow:0 20px 44px #1b0f292e;animation:rise .45s ease both}
  .aurora{position:absolute;inset:0;z-index:-1;filter:blur(60px);opacity:.75}
  .aurora span{position:absolute;border-radius:50%;animation:drift 20s ease-in-out infinite alternate}
  .aurora .a1{width:340px;height:340px;left:-80px;top:-180px;background:#7a3f9e}
  .aurora .a2{width:320px;height:320px;right:10%;bottom:-220px;background:#2a9d9f;animation-duration:24s}
  .chip{display:inline-flex;align-items:center;gap:8px;padding:5px 12px 5px 10px;border-radius:999px;font-size:11.5px;font-weight:600;color:#ffffffd9;background:#ffffff14;border:1px solid #ffffff24}
  .chip i{width:7px;height:7px;border-radius:50%;background:#5fd0cd;box-shadow:0 0 0 4px #5fd0cd33}
  .hero h2{margin:12px 0 6px;font-size:26px;font-weight:800;letter-spacing:-.03em}
  .hero p{margin:0;max-width:460px;color:#ffffffa6;font-size:14px;line-height:1.6}
  .hero-kpis{display:flex;gap:10px;flex-wrap:wrap}
  .hk{position:relative;display:flex;flex-direction:column;align-items:flex-start;gap:2px;min-width:104px;padding:12px 16px;border-radius:16px;cursor:pointer;text-align:left;
    background:#ffffff12;border:1px solid #ffffff22;backdrop-filter:blur(10px);transition:background .15s,border-color .15s,transform .15s}
  .hk:hover{background:#ffffff1f;transform:translateY(-1px)}
  .hk.on{background:#fff;color:#17111f;border-color:#fff}
  .hk small{font-size:11.5px;font-weight:600;opacity:.75}
  .hk b{font-size:24px;font-weight:800;line-height:1.1;letter-spacing:-.02em}
  .hk .dot{position:absolute;top:10px;right:10px;width:8px;height:8px;border-radius:50%;background:#e2557f;box-shadow:0 0 0 3px #e2557f40}
  .hk.rate{flex-direction:row;align-items:center;gap:10px;cursor:default}
  .hk.rate:hover{transform:none;background:#ffffff12}
  .ring{width:40px;height:40px;transform:rotate(-90deg)}
  .ring circle{fill:none;stroke-width:5}
  .ring .rb{stroke:#ffffff26}
  .ring .rf{stroke:#5fd0cd;stroke-linecap:round;transition:stroke-dasharray .6s ease}

  /* ---- Boîte ---- */
  .inbox{display:grid;grid-template-columns:minmax(0,1fr) minmax(360px,.85fr);background:#fff;border:1px solid var(--line);border-radius:24px;
    box-shadow:0 1px 2px #17111f08,0 10px 30px #4a27660d;overflow:hidden;min-height:620px;animation:rise .5s ease both}
  .list-col{display:flex;flex-direction:column;min-width:0;border-right:1px solid var(--line)}
  .toolbar{display:flex;justify-content:space-between;align-items:center;gap:10px;padding:18px 18px 12px}
  .seg{display:inline-flex;padding:4px;border-radius:12px;background:#f4f1f7}
  .seg button{display:inline-flex;align-items:center;gap:7px;border:0;background:transparent;padding:8px 13px;border-radius:9px;font-size:13px;font-weight:700;color:var(--text-soft);cursor:pointer;transition:background .15s,color .15s,box-shadow .15s}
  .seg button span{min-width:20px;padding:1px 6px;border-radius:6px;background:#e9e4ef;font-size:11px;text-align:center}
  .seg button.on{background:#fff;color:var(--ink);box-shadow:0 1px 3px #17111f1a}
  .seg button.on span{background:var(--violet);color:#fff}
  .tb-actions{display:flex;gap:6px}
  .ibtn{width:36px;height:36px;display:grid;place-items:center;border:1px solid var(--line);background:#fff;border-radius:10px;color:var(--text);cursor:pointer;transition:background .15s,color .15s,border-color .15s}
  .ibtn svg{width:17px;height:17px}
  .ibtn:hover:not(:disabled){background:var(--orchid-soft);color:var(--violet);border-color:#e1d3ec}
  .ibtn:disabled{opacity:.4;cursor:default}
  .ibtn.spin svg{animation:spin 1s linear infinite}

  .search{display:flex;align-items:center;gap:10px;margin:0 18px;height:44px;padding:0 14px;border-radius:12px;background:#faf9fc;border:1px solid var(--line);color:var(--text-soft);transition:border-color .15s,box-shadow .15s,background .15s}
  .search:focus-within{background:#fff;border-color:var(--orchid);box-shadow:0 0 0 4px #9b5fb024}
  .search svg{width:17px;height:17px}
  .search input{flex:1;min-width:0;border:0;outline:0;background:transparent;font:500 13.5px inherit;color:var(--ink)}

  .kinds{display:flex;gap:6px;flex-wrap:wrap;padding:12px 18px 14px;border-bottom:1px solid var(--line)}
  .kinds button{--c:var(--violet);display:inline-flex;align-items:center;gap:6px;height:30px;padding:0 11px;border-radius:999px;border:1px solid var(--line);background:#fff;font-size:12px;font-weight:600;color:var(--text);cursor:pointer;transition:all .15s}
  .kinds button svg{width:14px;height:14px;color:var(--c)}
  .kinds button span{font-size:11px;color:var(--text-soft)}
  .kinds button:hover{border-color:#d9cfe3}
  .kinds button.on{background:var(--ink);border-color:var(--ink);color:#fff}
  .kinds button.on svg,.kinds button.on span{color:#fff}
  .kinds [data-kind=payment]{--c:#2a9d9f}.kinds [data-kind=maintenance]{--c:#d9851a}.kinds [data-kind=colocation]{--c:#9b5fb0}.kinds [data-kind=system]{--c:#6f6280}

  .error{display:flex;gap:10px;align-items:flex-start;margin:14px 18px 0;padding:12px 14px;border-radius:12px;background:#fff5f7;border:1px solid #f7d2dc;color:#a8264c;font-size:13px}

  .list{flex:1;overflow:auto;max-height:680px;padding:6px 10px 14px}
  .day{display:flex;align-items:center;gap:8px;margin:14px 10px 6px;font-size:11px;font-weight:800;letter-spacing:1px;text-transform:uppercase;color:var(--text-soft)}
  .day span{font-size:10.5px;padding:1px 7px;border-radius:6px;background:#f4f1f7;letter-spacing:0}
  .day::after{content:'';flex:1;height:1px;background:var(--line)}
  .row{--c:#4a2766;--s:#f0e7f8;position:relative;display:grid;grid-template-columns:auto 1fr;gap:13px;width:100%;padding:13px 12px;margin:2px 0;border:1px solid transparent;border-radius:14px;
    background:transparent;text-align:left;cursor:pointer;transition:background .15s,border-color .15s}
  .row:hover{background:#faf8fc}
  .row.sel{background:#f7f2fb;border-color:#e6d9f0}
  .row.sel::before{content:'';position:absolute;left:-10px;top:14px;bottom:14px;width:3px;border-radius:0 3px 3px 0;background:var(--c)}
  .row[data-kind=reservation],.d-head[data-kind=reservation]{--c:#5d3380;--s:#efe6fb}
  .row[data-kind=payment],.d-head[data-kind=payment]{--c:#2a9d9f;--s:#e3f4f4}
  .row[data-kind=maintenance],.d-head[data-kind=maintenance]{--c:#d9851a;--s:#fdf1df}
  .row[data-kind=colocation],.d-head[data-kind=colocation]{--c:#9b5fb0;--s:#f6eafa}
  .row[data-kind=system],.d-head[data-kind=system]{--c:#6f6280;--s:#f1eef4}
  .r-ico{position:relative;width:42px;height:42px;border-radius:13px;display:grid;place-items:center;background:var(--s);color:var(--c)}
  .r-ico svg{width:19px;height:19px}
  .row.unread .r-ico::after{content:'';position:absolute;top:-3px;right:-3px;width:11px;height:11px;border-radius:50%;background:#e2557f;border:2px solid #fff}
  .r-body{min-width:0}
  .r-line{display:flex;justify-content:space-between;align-items:baseline;gap:10px}
  .r-line b{font-size:14px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:var(--ink)}
  .row:not(.unread) .r-line b{font-weight:600;color:#3d3548}
  .r-line time{flex-shrink:0;font-size:11.5px;color:var(--text-soft)}
  .row.unread .r-line time{color:var(--violet);font-weight:700}
  .r-body small{display:block;margin-top:3px;font-size:12.5px;color:var(--text-soft);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .r-tags{display:flex;gap:5px;flex-wrap:wrap;margin-top:8px}

  .tag{display:inline-flex;align-items:center;gap:5px;font-size:10.5px;font-weight:700;padding:3px 8px;border-radius:6px;background:#f3f1f6;color:var(--text-soft)}
  .tag i{width:6px;height:6px;border-radius:50%;background:currentColor}
  .tag.kind{background:var(--s);color:var(--c)}
  .tag.st-sent{background:#e3f4f4;color:#1f7d7f}
  .tag.st-pending{background:#fff4e0;color:#a5640c}
  .tag.st-failed{background:#fdecef;color:#b0284f}
  .tag.plain{background:transparent;border:1px solid var(--line)}

  .skel{display:flex;gap:13px;padding:13px 12px}
  .skel i{width:42px;height:42px;border-radius:13px}
  .skel span{flex:1;display:flex;flex-direction:column;gap:8px;padding-top:4px}
  .skel b{height:12px;width:55%;border-radius:6px}.skel em{height:10px;width:85%;border-radius:6px}
  .skel i,.skel b,.skel em{display:block;background:linear-gradient(90deg,#f1ecf5 25%,#faf8fc 50%,#f1ecf5 75%);background-size:200% 100%;animation:shimmer 1.2s infinite}

  .empty,.no-sel{display:flex;flex-direction:column;align-items:center;gap:6px;padding:50px 20px;text-align:center}
  .e-ico{width:56px;height:56px;border-radius:18px;display:grid;place-items:center;background:#e3f4f4;color:#2a9d9f;margin-bottom:8px}
  .e-ico svg{width:24px;height:24px}
  .empty b,.no-sel b{font-size:15px}
  .empty small,.no-sel small{font-size:13px;color:var(--text-soft);max-width:280px;line-height:1.5}
  .empty .btn{margin-top:10px}

  /* ---- Détail ---- */
  .detail-col{min-width:0;background:linear-gradient(180deg,#fcfbfd,#fff 200px);padding:26px 28px;overflow:auto;max-height:860px}
  .no-sel{height:100%;justify-content:center}
  .ns-art{position:relative;width:120px;height:90px;margin-bottom:16px}
  .ns-art span{position:absolute;left:10px;right:10px;height:26px;border-radius:9px;background:#fff;border:1px solid var(--line);box-shadow:0 6px 16px #4a27660f}
  .ns-art span:nth-child(1){top:0;left:24px;right:24px;opacity:.5}
  .ns-art span:nth-child(2){top:20px;left:14px;right:14px;opacity:.75}
  .ns-art span:nth-child(3){top:42px;left:0;right:0;height:40px;background:linear-gradient(90deg,#f3ecf8,#e3f4f4)}
  .d-head{--c:#4a2766;--s:#f0e7f8;position:relative;display:flex;flex-direction:column;align-items:flex-start;gap:10px;padding-bottom:20px;border-bottom:1px solid var(--line);animation:rise .3s ease both}
  .d-head .close{position:absolute;right:0;top:0}
  .d-ico{width:54px;height:54px;border-radius:16px;display:grid;place-items:center;background:var(--c);color:#fff;box-shadow:0 10px 22px color-mix(in srgb,var(--c) 35%,transparent)}
  .d-ico svg{width:24px;height:24px}
  .d-head h3{margin:0;font-size:21px;font-weight:800;letter-spacing:-.02em;line-height:1.25;padding-right:40px}
  .d-head small{font-size:12.5px;color:var(--text-soft);text-transform:capitalize}
  .d-msg{margin:20px 0 0;padding:16px 18px;border-radius:14px;background:#faf9fc;border:1px solid var(--line);font-size:14.5px;line-height:1.65;color:var(--text)}
  .d-title{margin:24px 0 12px;font-size:11px;font-weight:800;letter-spacing:1px;text-transform:uppercase;color:var(--text-soft)}
  .steps{list-style:none;margin:0;padding:0;display:flex;flex-direction:column}
  .steps li{position:relative;display:flex;gap:12px;padding-bottom:16px}
  .steps li:last-child{padding-bottom:0}
  .steps li:not(:last-child)::after{content:'';position:absolute;left:15px;top:34px;bottom:2px;width:2px;background:var(--line)}
  .steps li.done:not(:last-child)::after{background:#5fd0cd}
  .steps i{width:32px;height:32px;flex-shrink:0;border-radius:50%;display:grid;place-items:center;background:#f3f1f6;color:#b3abbf;border:2px solid #fff;box-shadow:0 0 0 1px var(--line)}
  .steps i svg{width:15px;height:15px;stroke-width:2.2}
  .steps li.done i{background:#2a9d9f;color:#fff;box-shadow:0 0 0 1px #2a9d9f,0 4px 10px #2a9d9f40}
  .steps li.fail i{background:#e2557f;color:#fff;box-shadow:0 0 0 1px #e2557f}
  .steps b{display:block;font-size:13.5px;margin-top:6px}
  .steps li:not(.done):not(.fail) b{color:var(--text-soft);font-weight:600}
  .steps small{font-size:12px;color:var(--text-soft)}
  .d-err{margin:16px 0 0;padding:12px 14px;border-radius:12px;background:#fff5f7;border:1px solid #f7d2dc;color:#a8264c;font-size:12.5px;overflow-wrap:anywhere}
  .d-err b{display:block;margin-bottom:3px}
  .meta{display:grid;grid-template-columns:1fr 1fr;gap:1px;margin:0;border-radius:14px;overflow:hidden;background:var(--line);border:1px solid var(--line)}
  .meta div{background:#fff;padding:11px 14px;min-width:0}
  .meta .wide{grid-column:1/-1}
  .meta dt{font-size:11px;font-weight:600;color:var(--text-soft);margin-bottom:3px}
  .meta dd{margin:0;font-size:13px;font-weight:600;overflow-wrap:anywhere}
  .meta code{font-size:11.5px;padding:2px 6px;border-radius:6px;background:#f4f1f7;color:var(--violet)}
  .d-actions{display:flex;gap:10px;flex-wrap:wrap;margin-top:22px;padding-top:20px;border-top:1px solid var(--line)}
  .btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;height:44px;padding:0 18px;border-radius:12px;font-size:14px;font-weight:700;cursor:pointer;border:1px solid transparent;transition:filter .15s,background .15s,transform .15s}
  .btn svg{width:17px;height:17px}
  .btn:disabled{opacity:.55;cursor:default}
  .btn.primary{flex:1;background:linear-gradient(180deg,#5a3179,#4a2766);color:#fff;box-shadow:0 1px 0 #ffffff26 inset,0 8px 18px #4a276633}
  .btn.primary:hover:not(:disabled){filter:brightness(1.12)}
  .btn.warn{flex:1;background:#fff4e0;color:#a5640c;border-color:#f5dcae}
  .btn.warn:hover:not(:disabled){background:#ffecc9}
  .btn.ghost{background:#fff;border-color:var(--line);color:var(--violet);height:38px;font-size:13px}
  .d-ok{display:inline-flex;align-items:center;gap:8px;font-size:13.5px;font-weight:700;color:#1f7d7f;padding:10px 14px;border-radius:12px;background:#e3f4f4}
  .d-ok svg{width:17px;height:17px;stroke-width:2.4}

  .toast{position:fixed;left:50%;bottom:28px;transform:translateX(-50%);z-index:50;display:flex;align-items:center;gap:10px;padding:12px 18px 12px 14px;border-radius:14px;background:#17111f;color:#fff;font-size:13.5px;font-weight:600;box-shadow:0 18px 40px #17111f4d;animation:toast .3s ease both}
  .toast svg{width:18px;height:18px;padding:3px;border-radius:50%;background:#2a9d9f;stroke-width:2.6}

  @keyframes rise{from{opacity:0;transform:translateY(8px)}to{opacity:1;transform:none}}
  @keyframes drift{to{transform:translate(50px,30px) scale(1.15)}}
  @keyframes spin{to{transform:rotate(360deg)}}
  @keyframes shimmer{to{background-position:-200% 0}}
  @keyframes toast{from{opacity:0;transform:translate(-50%,10px)}to{opacity:1;transform:translate(-50%,0)}}
  @media(max-width:1180px){
    .inbox{grid-template-columns:1fr}
    .list-col{border-right:0}
    .detail-col{display:none;border-top:1px solid var(--line);max-height:none}
    .inbox.has-sel .detail-col{display:block;order:-1;border-top:0;border-bottom:1px solid var(--line)}
    .list{max-height:none}
  }
  @media(max-width:600px){
    .hero{padding:22px 20px}.hk{min-width:0;flex:1 1 40%}
    .toolbar{flex-wrap:wrap}.seg{width:100%}.seg button{flex:1;justify-content:center;padding:8px 6px}
    .detail-col{padding:20px}.meta{grid-template-columns:1fr}
  }
  @media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
  `],
})
export class NotificationsComponent implements OnInit {
  /** Nombre de notifications non lues, pour le badge du menu. */
  @Output() unreadChange = new EventEmitter<number>();

  readonly meta = KIND_META;
  readonly kinds = Object.keys(KIND_META) as Kind[];
  readonly filters: { id: Filter; label: string }[] = [
    { id: 'all', label: 'Toutes' }, { id: 'unread', label: 'Non lues' }, { id: 'failed', label: 'En échec' },
  ];

  items: AppNotification[] = [];
  filter: Filter = 'all';
  kind: Kind | '' = '';
  query = '';
  loading = false;
  error = '';
  openId: number | null = null;
  busy = new Set<number>();
  busyAll = false;
  toast = '';
  private toastTimer?: ReturnType<typeof setTimeout>;

  constructor(private api: ApiService, public auth: AuthService) {}

  /** Texte d'accueil selon le rôle : chaque profil reçoit des notifications différentes. */
  get intro(): string {
    if (this.auth.hasRole('PROPRIETAIRE')) return 'Nouvelles réservations, paiements encaissés, incidents et disponibilité de vos chambres.';
    if (this.auth.hasRole('EQUIPE_TECHNIQUE')) return 'Incidents à traiter, interventions qui vous sont attribuées et clôtures enregistrées.';
    return 'Confirmations de réservation, paiements, colocations et suivi de vos signalements.';
  }

  roleName(r?: string | null): string {
    return r === 'PROPRIETAIRE' ? 'Propriétaire' : r === 'TECHNICIEN' ? 'Technicien' : r === 'CLIENT' ? 'Voyageur' : '—';
  }

  ngOnInit(): void { void this.load(); }

  get unreadCount(): number { return this.items.filter(n => !n.readAt).length; }
  get sentCount(): number { return this.items.filter(n => n.status === 'SENT').length; }
  get failedCount(): number { return this.items.filter(n => n.status !== 'SENT').length; }

  get selected(): AppNotification | undefined { return this.items.find(n => n.id === this.openId); }
  get deliveryRate(): number { return this.items.length ? Math.round(this.sentCount / this.items.length * 100) : 0; }
  get rateDash(): string { const c = 2 * Math.PI * 18; return `${(c * this.deliveryRate / 100).toFixed(1)} ${c.toFixed(1)}`; }
  kindCount(k: Kind): number { return this.items.filter(n => this.kindOf(n) === k).length; }

  countFor(f: Filter): number {
    return f === 'all' ? this.items.length : f === 'unread' ? this.unreadCount : this.failedCount;
  }

  get groups(): Group[] {
    const q = this.query.trim().toLowerCase();
    const visible = this.items.filter(n =>
      (this.filter !== 'unread' || !n.readAt) &&
      (this.filter !== 'failed' || n.status !== 'SENT') &&
      (!this.kind || this.kindOf(n) === this.kind) &&
      (!q || `${n.title} ${n.message} ${n.recipientEmail ?? ''}`.toLowerCase().includes(q)));

    const today = this.startOfDay(new Date());
    const yesterday = today - 86_400_000;
    const buckets: Group[] = [
      { label: "Aujourd'hui", items: [] }, { label: 'Hier', items: [] },
      { label: 'Cette semaine', items: [] }, { label: 'Plus ancien', items: [] },
    ];
    for (const n of visible) {
      const d = this.startOfDay(new Date(n.createdAt));
      const i = d >= today ? 0 : d >= yesterday ? 1 : d >= today - 6 * 86_400_000 ? 2 : 3;
      buckets[i].items.push(n);
    }
    return buckets.filter(b => b.items.length);
  }

  kindOf(n: AppNotification): Kind { return notificationKind(n); }

  statusLabel(s: AppNotification['status']): string {
    return s === 'SENT' ? 'Envoyée' : s === 'PENDING' ? 'En attente' : 'Échec';
  }

  relative(iso: string): string { return relativeTime(iso); }

  trackById(_: number, n: AppNotification): number { return n.id; }
  setFilter(f: Filter): void { this.filter = f; }
  resetFilters(): void { this.filter = 'all'; this.kind = ''; this.query = ''; }

  /** Ouvre le détail d'une notification et la marque comme lue. */
  toggle(n: AppNotification): void {
    this.openId = n.id;
    if (!n.readAt) void this.markRead(n, true);
  }

  async load(): Promise<void> {
    this.loading = true; this.error = '';
    try {
      await this.auth.refresh();
      const res = await this.api.get<AppNotification[]>('/api/notifications');
      this.items = Array.isArray(res) ? res : [];
      this.emitUnread();
    } catch {
      this.error = 'Impossible de charger les notifications. Vérifiez la Gateway (9000) et notification-service (8086).';
    } finally { this.loading = false; }
  }

  async markRead(n: AppNotification, silent = false): Promise<void> {
    if (this.busy.has(n.id)) return;
    this.busy.add(n.id);
    try {
      this.replace(await this.api.patch<AppNotification>(`/api/notifications/${n.id}/read`, {}));
      if (!silent) this.showToast('Notification marquée comme lue');
    } catch { this.showToast('Échec : impossible de marquer comme lue'); }
    finally { this.busy.delete(n.id); }
  }

  async markAllRead(): Promise<void> {
    this.busyAll = true;
    const unread = this.items.filter(n => !n.readAt);
    await Promise.all(unread.map(n => this.markRead(n, true)));
    this.busyAll = false;
    this.showToast(`${unread.length} notification(s) marquée(s) comme lue(s)`);
  }

  async retry(n: AppNotification): Promise<void> {
    this.busy.add(n.id);
    try {
      const updated = await this.api.post<AppNotification>(`/api/notifications/${n.id}/retry`, {});
      this.replace(updated);
      this.showToast(updated.status === 'SENT' ? 'Notification renvoyée avec succès' : 'Nouvel échec de l\u2019envoi');
    } catch { this.showToast('Échec de la relance'); }
    finally { this.busy.delete(n.id); }
  }

  private replace(updated: AppNotification): void {
    this.items = this.items.map(x => x.id === updated.id ? updated : x);
    this.emitUnread();
  }

  private emitUnread(): void { this.unreadChange.emit(this.unreadCount); }

  private showToast(msg: string): void {
    this.toast = msg;
    clearTimeout(this.toastTimer);
    this.toastTimer = setTimeout(() => this.toast = '', 2600);
  }

  private startOfDay(d: Date): number { return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime(); }
}
