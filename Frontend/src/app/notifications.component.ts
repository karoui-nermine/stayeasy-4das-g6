import { Component, AfterViewInit, ElementRef, EventEmitter, NgZone, OnDestroy, OnInit, Output } from '@angular/core';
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
export type Kind = 'reservation' | 'payment' | 'maintenance' | 'colocation' | 'accommodation' | 'system';

interface Group { label: string; items: AppNotification[]; }

/** Type visuel d'une notification, déduit de son type et du service source. */
export function notificationKind(n: AppNotification): Kind {
  const t = `${n.type ?? ''} ${n.sourceService ?? ''}`.toUpperCase();
  if (t.includes('RESERVATION')) return 'reservation';
  if (t.includes('PAYMENT') || t.includes('FACTURATION') || t.includes('INVOICE')) return 'payment';
  if (t.includes('MAINTENANCE')) return 'maintenance';
  if (t.includes('COLOCATION')) return 'colocation';
  if (t.includes('ACCOMMODATION')) return 'accommodation';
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
  accommodation: { label: 'Hébergement', icon: 'M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1v-8Z' },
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
      <div class="sparks" aria-hidden="true"><i *ngFor="let p of sparks" [style.--x]="p.x" [style.--w]="p.w" [style.--d]="p.d" [style.--t]="p.t" [style.--s]="p.s"></i></div>
      <svg class="trail" viewBox="0 0 1000 200" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
        <path class="way" d="M1010 24 C 860 190 640 12 420 40 S 190 20 96 92"/><path class="plane" d="M9 0-8-7-4 0-8 7Z"/>
      </svg>
      <div class="hero-main">
      <div class="bell-art" [class.quiet]="!unreadCount" aria-hidden="true">
        <span class="wave"></span><span class="wave"></span>
        <span class="orb o1"><svg viewBox="0 0 24 24"><path [attr.d]="meta.payment.icon"/></svg></span>
        <span class="orb o2"><svg viewBox="0 0 24 24"><path [attr.d]="meta.reservation.icon"/></svg></span>
        <span class="orb o3"><svg viewBox="0 0 24 24"><path [attr.d]="meta.colocation.icon"/></svg></span>
        <span class="bell-disc"><svg viewBox="0 0 24 24"><path class="bc" d="M10.3 20a2 2 0 0 0 3.4 0"/><path class="bb" d="M6 8a6 6 0 1 1 12 0c0 7 3 8 3 8H3s3-1 3-8Z"/></svg></span>
        <span class="bell-n" *ngIf="unreadCount">{{unreadCount > 99 ? '99+' : unreadCount}}</span>
      </div>
      <div class="hero-text">
        <span class="chip"><i></i>MS6 · Espace {{auth.roleLabel}}</span>
        <h2>Centre de notifications</h2>
        <p>{{intro}}</p>
      </div>
      </div>
      <div class="hero-kpis">
        <button class="hk" [class.on]="filter==='all'" (click)="setFilter('all')"><small>Total</small><b>{{up(items.length)}}</b></button>
        <button class="hk" [class.on]="filter==='unread'" (click)="setFilter('unread')"><small>Non lues</small><b>{{up(unreadCount)}}</b><i class="dot pink" *ngIf="unreadCount"></i></button>
        <button class="hk" [class.on]="filter==='failed'" (click)="setFilter('failed')"><small>En échec</small><b>{{up(failedCount)}}</b></button>
        <div class="hk rate">
          <svg class="ring" viewBox="0 0 44 44"><circle cx="22" cy="22" r="18" class="rb"/><circle cx="22" cy="22" r="18" class="rf" [attr.stroke-dasharray]="rateDash"/></svg>
          <span><small>Taux d'envoi</small><b>{{up(deliveryRate)}}%</b></span>
        </div>
      </div>
    </div>

    <!-- ============ Boîte de réception ============ -->
    <div class="inbox" [class.has-sel]="selected" [class.all-read]="celebrate">
      <!-- Colonne liste -->
      <div class="list-col">
        <div class="toolbar">
          <div class="seg" role="tablist" [style.--at]="filterIndex">
            <button *ngFor="let f of filters" role="tab" [attr.aria-selected]="filter===f.id" [class.on]="filter===f.id" (click)="setFilter(f.id)">
              {{f.label}}<span>{{countFor(f.id)}}</span>
            </button>
          </div>
          <div class="tb-actions">
            <button class="ibtn" (click)="markAllRead()" [disabled]="!unreadCount || busyAll" title="Tout marquer comme lu" aria-label="Tout marquer comme lu">
              <svg viewBox="0 0 24 24"><path d="m2 12 4 4 7-8m-2 8 1 0 8-9"/></svg>
            </button>
            <button class="ibtn" (click)="refresh()" [class.spin]="loading" title="Actualiser" aria-label="Actualiser">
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
          <ng-container *ngFor="let g of groups; trackBy: trackGroup">
            <h3 class="day">{{g.label}}<span>{{g.items.length}}</span></h3>
            <button *ngFor="let n of g.items; trackBy: trackById; index as i" class="row" [style.--i]="i"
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
        <!-- ngFor suivi par id : le bloc est recréé (donc ré-animé) seulement quand on change de notification -->
        <div class="d-anim" *ngFor="let n of selectedList; trackBy: trackById">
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
            <div class="wide"><dt>Type</dt><dd>{{n.type}}</dd></div>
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
            <button class="btn del" *ngIf="confirmId!==n.id" (click)="confirmId=n.id" [disabled]="busy.has(n.id)">
              <svg viewBox="0 0 24 24"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/></svg>Supprimer
            </button>
            <div class="d-confirm" *ngIf="confirmId===n.id" role="alert">
              <span>Supprimer définitivement cette notification ?</span>
              <button class="btn ghost" (click)="confirmId=null">Annuler</button>
              <button class="btn del solid" (click)="remove(n)" [disabled]="busy.has(n.id)">Oui, supprimer</button>
            </div>
          </div>
        </div>
        <ng-container *ngIf="!selected">
          <div class="no-sel">
            <span class="ns-art" aria-hidden="true"><span></span><span></span><span></span></span>
            <b>Sélectionnez une notification</b>
            <small>Son contenu, son parcours (créée, envoyée, lue) et ses informations s'afficheront ici.</small>
          </div>
        </ng-container>
      </aside>
    </div>

    <div class="party" *ngIf="celebrate" aria-hidden="true"><i *ngFor="let p of confetti" [style.--x]="p.x" [style.--y]="p.y" [style.--r]="p.r" [style.--k]="p.k" [style.--t]="p.t"></i></div>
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
  .kinds [data-kind=payment]{--c:#2a9d9f}.kinds [data-kind=maintenance]{--c:#d9851a}.kinds [data-kind=colocation]{--c:#9b5fb0}.kinds [data-kind=accommodation]{--c:#3f6fd1}.kinds [data-kind=system]{--c:#6f6280}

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
  .row[data-kind=accommodation],.d-head[data-kind=accommodation]{--c:#3f6fd1;--s:#e8eefb}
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
  .btn.del{background:#fff;color:#b0284f;border-color:#f3cdd8}
  .btn.del:hover:not(:disabled){background:#fdecef}
  .btn.del.solid{height:38px;font-size:13px;background:#b0284f;color:#fff;border-color:#b0284f}
  .btn.del.solid:hover:not(:disabled){background:#96203f}
  .d-confirm{display:flex;flex-wrap:wrap;align-items:center;justify-content:flex-end;gap:10px;flex:1 1 100%;padding:12px 14px;border-radius:14px;background:#fdecef;color:#7d1c38;font-size:13.5px;font-weight:600;animation:rise .3s var(--ease) both}
  .d-confirm span{flex:1 1 180px}
  .btn.ghost{background:#fff;border-color:var(--line);color:var(--violet);height:38px;font-size:13px}
  .d-ok{display:inline-flex;align-items:center;gap:8px;font-size:13.5px;font-weight:700;color:#1f7d7f;padding:10px 14px;border-radius:12px;background:#e3f4f4}
  .d-ok svg{width:17px;height:17px;stroke-width:2.4}

  .toast{position:fixed;left:50%;bottom:28px;transform:translateX(-50%);z-index:50;display:flex;align-items:center;gap:10px;padding:12px 18px 12px 14px;border-radius:14px;background:#17111f;color:#fff;font-size:13.5px;font-weight:600;box-shadow:0 18px 40px #17111f4d;animation:toast .3s ease both}
  .toast svg{width:18px;height:18px;padding:3px;border-radius:50%;background:#2a9d9f;stroke-width:2.6}

  /* ================= Mouvement (memes couleurs que le site) ================= */
  .nf{--ease:cubic-bezier(.2,.8,.2,1);--spring:cubic-bezier(.34,1.56,.64,1)}

  /* Cloche illustree du bandeau */
  .hero-main{flex:1 1 380px;display:flex;align-items:center;gap:26px;min-width:0}
  .hero-kpis{flex:0 1 auto}
  .hk.rate small{display:block}
  .bell-art{position:relative;width:112px;height:112px;flex-shrink:0;display:grid;place-items:center}
  .bell-disc{position:relative;z-index:1;width:74px;height:74px;border-radius:24px;display:grid;place-items:center;color:#fff;
    background:linear-gradient(145deg,#9b5fb0,#5d3380);border:1px solid #ffffff33;box-shadow:0 16px 32px #1b0f2980,0 1px 0 #ffffff40 inset;animation:pop .7s var(--spring) backwards}
  .bell-disc svg{width:36px;height:36px;overflow:visible}
  .bell-disc .bb{transform-origin:12px 3px;animation:swing 3.6s ease-in-out .8s infinite}
  .bell-disc .bc{transform-origin:12px 3px;animation:clap 3.6s ease-in-out .8s infinite}
  .wave{position:absolute;inset:19px;border-radius:26px;border:1.5px solid #5fd0cd;opacity:0;animation:wave 3.6s ease-out .9s infinite}
  .wave:nth-child(2){animation-delay:1.3s}
  .bell-n{position:absolute;z-index:2;top:8px;right:8px;min-width:26px;height:26px;padding:0 7px;border-radius:13px;display:grid;place-items:center;
    background:#e2557f;color:#fff;font-size:12.5px;font-weight:800;border:3px solid #2b173f;animation:pop .5s var(--spring) .5s backwards}
  .orb{position:absolute;width:30px;height:30px;border-radius:10px;display:grid;place-items:center;color:#fff;background:#ffffff1c;border:1px solid #ffffff2e;animation:bob 5s ease-in-out infinite}
  .orb svg{width:15px;height:15px}
  .orb.o1{left:-4px;top:14px;color:#5fd0cd}
  .orb.o2{left:4px;bottom:0;animation-delay:-1.7s}
  .orb.o3{right:-6px;bottom:16px;color:#d9b8e6;animation-delay:-3.2s}
  .bell-art.quiet .bb,.bell-art.quiet .bc,.bell-art.quiet .wave{animation:none}

  .hero h2,.hero p,.hero .chip{animation:rise .6s var(--ease) backwards}
  .hero h2{animation-delay:.08s}.hero p{animation-delay:.16s}
  .chip i{animation:breathe 2.4s ease-in-out infinite}
  .hk{animation:rise .55s var(--ease) backwards;transition:background .25s,border-color .25s,color .25s,transform .25s var(--ease),box-shadow .25s}
  .hk:nth-child(1){animation-delay:.14s}.hk:nth-child(2){animation-delay:.2s}.hk:nth-child(3){animation-delay:.26s}.hk:nth-child(4){animation-delay:.32s}
  .hk:not(.rate):hover{transform:translateY(-4px);box-shadow:0 14px 26px #1b0f2966}
  .hk:not(.rate):active{transform:scale(.97)}
  .hk b{font-variant-numeric:tabular-nums}
  .hk .dot::after{content:'';position:absolute;inset:0;border-radius:50%;background:#e2557f;animation:ping 2s ease-out infinite}
  .ring .rf{transition:stroke-dasharray 1.1s var(--ease)}

  /* Filtre : la pastille blanche glisse d'un onglet a l'autre */
  .seg{position:relative;display:inline-grid;grid-template-columns:repeat(3,1fr)}
  .seg::before{content:'';position:absolute;top:4px;bottom:4px;left:4px;width:calc((100% - 8px)/3);border-radius:9px;background:#fff;box-shadow:0 2px 8px #4a27661f;
    transform:translateX(calc(var(--at,0)*100%));transition:transform .38s var(--ease)}
  .seg button{position:relative;justify-content:center;white-space:nowrap}
  .seg button.on{background:transparent;box-shadow:none}
  .seg button span{transition:background .25s,color .25s}
  .ibtn{transition:background .2s,color .2s,border-color .2s,transform .2s var(--ease)}
  .ibtn:hover:not(:disabled){transform:translateY(-2px)}
  .ibtn:active:not(:disabled){transform:scale(.92)}
  .search svg{transition:transform .3s var(--spring),color .2s}
  .search:focus-within svg{transform:scale(1.15) rotate(-8deg);color:var(--orchid)}
  .kinds button{transition:background .2s,border-color .2s,color .2s,transform .2s var(--ease)}
  .kinds button:hover{transform:translateY(-2px)}
  .kinds button:active{transform:scale(.95)}

  /* Lignes : arrivee en cascade, reaction au survol */
  .day{animation:rise .4s var(--ease) backwards}
  .row{overflow:hidden;animation:slide .5s var(--ease) calc(min(var(--i,0),9)*45ms) backwards;transition:background .2s,border-color .2s,transform .3s var(--ease),box-shadow .3s}
  .row:hover{transform:translateX(5px);background:#fff;border-color:var(--line);box-shadow:0 10px 24px #4a276614}
  .row:active{transform:translateX(5px) scale(.99)}
  .row{background-origin:border-box}
  .row.unread{background-image:linear-gradient(90deg,var(--s),transparent 42%)}
  .row.unread:not(:hover):not(.sel) .r-ico{background:#fff}
  .row.unread:hover{background-image:linear-gradient(90deg,var(--s),#fff 60%)}
  .row.sel,.row.sel:hover{background:#f7f2fb none;border-color:#e6d9f0;transform:none;box-shadow:none}
  .row.sel::before{left:0;animation:grow .35s var(--ease)}
  .r-ico{transition:transform .35s var(--spring),background .25s,color .25s}
  .row:hover .r-ico,.row.sel .r-ico{background:var(--c);color:#fff}
  .row:hover .r-ico{transform:rotate(-8deg) scale(1.08)}
  .row.unread .r-ico::before{content:'';position:absolute;top:-1px;right:-1px;width:11px;height:11px;border-radius:50%;background:#e2557f;animation:ping 2.2s ease-out infinite}
  .row.unread .r-ico::after{animation:pop .4s var(--spring) backwards}

  /* Detail : les blocs se deposent un a un, le parcours se trace */
  .d-anim>*{animation:rise .5s var(--ease) backwards}
  .d-anim>*:nth-child(2){animation-delay:.07s}.d-anim>*:nth-child(3),.d-anim>*:nth-child(4){animation-delay:.13s}
  .d-anim>*:nth-child(n+5){animation-delay:.2s}
  .d-ico{animation:pop .55s var(--spring) .05s backwards}
  .steps li:not(:last-child)::after{transform-origin:top;animation:draw .45s ease-out backwards;transition:background .4s}
  .steps li:nth-child(1)::after{animation-delay:.4s}.steps li:nth-child(2)::after{animation-delay:.75s}
  .steps i{transition:background .4s,color .4s,box-shadow .4s;animation:pop .45s var(--spring) backwards}
  .steps li:nth-child(1) i{animation-delay:.25s}.steps li:nth-child(2) i{animation-delay:.6s}.steps li:nth-child(3) i{animation-delay:.95s}
  .btn{position:relative;overflow:hidden;transition:filter .2s,background .2s,transform .2s var(--ease),box-shadow .2s}
  .btn:hover:not(:disabled){transform:translateY(-2px)}
  .btn:active:not(:disabled){transform:scale(.97)}
  .btn.primary::after{content:'';position:absolute;inset:0;background:linear-gradient(100deg,transparent 35%,#ffffff40 50%,transparent 65%);transform:translateX(-110%)}
  .btn.primary:hover:not(:disabled)::after{transform:translateX(110%);transition:transform .7s ease}
  .d-ok{animation:pop .45s var(--spring) backwards}
  .d-ok svg path,.toast svg path,.e-ico svg path{stroke-dasharray:40;animation:trace .6s ease-out .2s backwards}

  .ns-art span{animation:bob 5s ease-in-out infinite}
  .ns-art span:nth-child(2){animation-delay:-.5s}.ns-art span:nth-child(3){animation-delay:-1s}
  .no-sel b,.no-sel small{animation:rise .5s var(--ease) backwards}
  .e-ico{animation:pop .5s var(--spring) backwards}
  .toast{overflow:hidden;animation:toast .45s var(--spring) both}
  .toast::after{content:'';position:absolute;left:0;right:0;bottom:0;height:3px;background:linear-gradient(90deg,#9b5fb0,#5fd0cd);transform-origin:left;animation:drain 2.6s linear forwards}
  button:focus-visible{outline:2px solid #9b5fb0;outline-offset:2px}

  /* ================= Deuxieme couche d'animations ================= */
  /* Bandeau : lumiere qui suit la souris, etincelles, avion en papier qui rejoint la cloche */
  .hero::before{content:'';position:absolute;z-index:-1;left:0;top:0;width:420px;height:420px;margin:-210px 0 0 -210px;border-radius:50%;pointer-events:none;
    background:radial-gradient(circle,#9b5fb066,transparent 65%);transform:translate(var(--mx,70%),var(--my,40%));opacity:0;transition:opacity .5s}
  .hero.lit::before{opacity:1}
  .sparks{position:absolute;inset:0;z-index:-1;pointer-events:none}
  .sparks i{position:absolute;bottom:-8px;left:var(--x);width:var(--w);height:var(--w);border-radius:50%;background:#5fd0cd;opacity:0;animation:float-up var(--d) linear var(--t) infinite}
  .sparks i:nth-child(even){background:#d9b8e6}
  .trail{position:absolute;inset:0;z-index:-1;width:100%;height:100%;stroke:none;pointer-events:none}
  .trail .way{fill:none;stroke:#ffffff;stroke-opacity:.13;stroke-width:1.5;stroke-dasharray:3 9;animation:dash 3s linear infinite}
  .trail .plane{fill:#5fd0cd;offset-path:path('M1010 24 C 860 190 640 12 420 40 S 190 20 96 92');offset-rotate:auto;animation:fly 9s cubic-bezier(.45,.05,.55,.95) 1.2s infinite backwards}
  .hero h2{background:linear-gradient(100deg,#fff 40%,#5fd0cd 50%,#d9b8e6 56%,#fff 66%) 100% 0/260% 100%;-webkit-background-clip:text;background-clip:text;color:transparent;
    animation:rise .6s var(--ease) .08s backwards,gleam 7s ease-in-out 1.4s infinite}
  .bell-disc{transition:transform .4s var(--spring)}
  .bell-art:hover .bell-disc{transform:scale(1.1) rotate(-5deg)}

  /* Boite : fil lumineux en haut */
  .inbox{position:relative}
  .inbox::before{content:'';position:absolute;z-index:2;top:0;left:0;right:0;height:3px;background:linear-gradient(90deg,#4a2766,#9b5fb0,#5fd0cd,#2a9d9f,#9b5fb0,#4a2766) 0 0/200% 100%;animation:shimmer 7s linear infinite}
  .kinds button{animation:rise .45s var(--ease) backwards}
  .kinds button:nth-child(2){animation-delay:.06s}.kinds button:nth-child(3){animation-delay:.12s}.kinds button:nth-child(4){animation-delay:.18s}.kinds button:nth-child(5){animation-delay:.24s}.kinds button:nth-child(6){animation-delay:.3s}

  /* Lignes : reflet au survol et geste propre a chaque type */
  .row::after{content:'';position:absolute;inset:0;pointer-events:none;background:linear-gradient(100deg,transparent 38%,#ffffffcc 50%,transparent 62%);transform:translateX(-110%)}
  .row:hover::after{transform:translateX(110%);transition:transform .8s ease}
  .row:hover[data-kind=reservation] .r-ico svg{animation:hop .6s ease}
  .row:hover[data-kind=payment] .r-ico svg{animation:pay .7s ease}
  .row:hover[data-kind=maintenance] .r-ico svg{animation:turn .8s ease}
  .row:hover[data-kind=colocation] .r-ico svg{animation:beat .7s ease}
  .row:hover[data-kind=accommodation] .r-ico svg{animation:hop .6s ease}
  .row:hover[data-kind=system] .r-ico svg{transform-origin:50% 10%;animation:shake .7s ease}
  .tag.st-pending i{animation:blink 1.4s ease-in-out infinite}
  .inbox.all-read .row{animation:slide .5s var(--ease) calc(min(var(--i,0),9)*45ms) backwards,sweep .7s ease calc(min(var(--i,0),9)*70ms)}

  /* Detail : halo de l'icone, fond qui respire, champs en cascade */
  .d-ico{position:relative}
  .d-ico::before,.d-ico::after{content:'';position:absolute;inset:0;border-radius:16px;border:2px solid var(--c);opacity:0;animation:wave 2.8s ease-out .6s infinite}
  .d-ico::after{animation-delay:1.2s}
  .d-head h3{animation:slide .5s var(--ease) .12s backwards}
  .d-msg{position:relative;overflow:hidden}
  .d-msg::before{content:'';position:absolute;left:0;top:0;bottom:0;width:3px;background:linear-gradient(#9b5fb0,#5fd0cd);transform-origin:top;animation:grow .6s var(--ease) .3s backwards}
  .meta div{animation:rise .4s var(--ease) backwards;transition:background .25s}
  .meta div:nth-child(1),.meta div:nth-child(2){animation-delay:.35s}.meta div:nth-child(3),.meta div:nth-child(4){animation-delay:.45s}.meta div:nth-child(n+5){animation-delay:.55s}
  .meta div:hover{background:#faf7fc}

  /* Confettis quand tout est lu */
  .party{position:fixed;inset:0;z-index:60;pointer-events:none;overflow:hidden}
  .party i{position:absolute;left:50%;top:42%;width:9px;height:14px;border-radius:2px;background:var(--k);opacity:0;animation:confetti 1.9s cubic-bezier(.15,.7,.4,1) var(--t) both}
  .party i:nth-child(3n){width:9px;height:9px;border-radius:50%}

  @keyframes float-up{0%{transform:none;opacity:0}15%{opacity:.75}100%{transform:translate(var(--s),-260px);opacity:0}}
  @keyframes dash{to{stroke-dashoffset:-24}}
  @keyframes fly{0%{offset-distance:0%;opacity:0}8%{opacity:.85}52%{opacity:.85}60%,100%{offset-distance:100%;opacity:0}}
  @keyframes gleam{0%,30%{background-position:100% 0}75%,100%{background-position:0 0}}
  @keyframes hop{30%{transform:translateY(-5px)}60%{transform:translateY(1px)}}
  @keyframes pay{35%{transform:translateX(6px)}65%{transform:translateX(-3px)}}
  @keyframes turn{25%{transform:rotate(-28deg)}55%{transform:rotate(24deg)}80%{transform:rotate(-8deg)}}
  @keyframes beat{30%{transform:scale(1.25)}55%{transform:scale(.94)}}
  @keyframes shake{20%{transform:rotate(16deg)}45%{transform:rotate(-13deg)}70%{transform:rotate(7deg)}}
  @keyframes blink{50%{opacity:.25}}
  @keyframes sweep{35%{background-color:#e3f4f4;transform:translateX(8px)}}
  @keyframes confetti{0%{opacity:0;transform:translate(-50%,0) scale(.4)}12%{opacity:1}55%{opacity:1}100%{opacity:0;transform:translate(calc(-50% + var(--x)),var(--y)) rotate(var(--r)) scale(1)}}

  @keyframes pop{from{opacity:0;transform:scale(.6)}to{opacity:1;transform:none}}
  @keyframes slide{from{opacity:0;transform:translateX(-18px)}to{opacity:1;transform:none}}
  @keyframes grow{from{transform:scaleY(0)}to{transform:none}}
  @keyframes draw{from{transform:scaleY(0)}to{transform:none}}
  @keyframes trace{from{stroke-dashoffset:40}to{stroke-dashoffset:0}}
  @keyframes drain{from{transform:none}to{transform:scaleX(0)}}
  @keyframes bob{0%,100%{transform:none}50%{transform:translateY(-6px)}}
  @keyframes breathe{50%{box-shadow:0 0 0 7px #5fd0cd1a}}
  @keyframes ping{0%{transform:scale(1);opacity:.7}70%,100%{transform:scale(2.6);opacity:0}}
  @keyframes wave{0%{transform:scale(.95);opacity:.8}45%,100%{transform:scale(1.7);opacity:0}}
  @keyframes swing{0%,42%,100%{transform:rotate(0)}6%{transform:rotate(15deg)}13%{transform:rotate(-13deg)}20%{transform:rotate(9deg)}27%{transform:rotate(-6deg)}34%{transform:rotate(3deg)}}
  @keyframes clap{0%,44%,100%{transform:rotate(0)}8%{transform:rotate(-12deg)}15%{transform:rotate(13deg)}22%{transform:rotate(-9deg)}30%{transform:rotate(5deg)}}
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
    .hero-main{gap:18px}.bell-art{width:84px;height:84px}.bell-disc{width:58px;height:58px;border-radius:19px}.bell-disc svg{width:28px;height:28px}
    .wave{inset:13px;border-radius:21px}.bell-n{top:2px;right:2px}.orb,.trail{display:none}
    .seg{display:grid}.seg button{gap:5px}
    .hero{padding:22px 20px}.hk{min-width:0;flex:1 1 40%}
    .toolbar{flex-wrap:wrap}.seg{width:100%}.seg button{flex:1;justify-content:center;padding:8px 6px}
    .detail-col{padding:20px}.meta{grid-template-columns:1fr}
  }
  @media(prefers-reduced-motion:reduce){*,*::before,*::after{animation:none!important;transition:none!important}.sparks,.trail,.party{display:none}.hero h2{color:#fff;background:none}}
  `],
})
export class NotificationsComponent implements OnInit, AfterViewInit, OnDestroy {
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
  /** Notification dont la suppression attend une confirmation. */
  confirmId: number | null = null;
  busy = new Set<number>();
  busyAll = false;
  toast = '';
  /** Avancement (0 → 1) du compteur animé des chiffres du bandeau. */
  private progress = 0;
  private frame = 0;
  private epoch = 0;
  private partyTimer?: ReturnType<typeof setTimeout>;
  /** Vrai pendant les confettis, juste après « Tout marquer comme lu ». */
  celebrate = false;
  readonly sparks = Array.from({ length: 14 }, (_, i) => ({
    x: `${(i * 37 + 6) % 100}%`, w: `${3 + i % 3}px`, d: `${7 + i % 5}s`, t: `${-(i * 1.3).toFixed(1)}s`, s: `${(i % 2 ? 1 : -1) * (12 + i * 2)}px`,
  }));
  readonly confetti = Array.from({ length: 42 }, (_, i) => {
    const angle = i / 42 * Math.PI * 2, reach = 170 + (i * 53) % 260;
    return {
      x: `${Math.round(Math.cos(angle) * reach)}px`, y: `${Math.round(Math.sin(angle) * reach * .7 + 190)}px`, r: `${(i * 97) % 720 - 360}deg`,
      k: ['#9b5fb0', '#5fd0cd', '#2a9d9f', '#e2557f', '#5d3380', '#d9b8e6'][i % 6], t: `${(i % 5) * 30}ms`,
    };
  });
  private toastTimer?: ReturnType<typeof setTimeout>;

  constructor(private api: ApiService, public auth: AuthService, private host: ElementRef<HTMLElement>, private zone: NgZone) {}

  /** Texte d'accueil selon le rôle : chaque profil reçoit des notifications différentes. */
  get intro(): string {
    if (this.auth.hasRole('ADMIN')) return 'Toutes les notifications envoyées sur la plateforme, pour tous les rôles.';
    if (this.auth.hasRole('PROPRIETAIRE')) return 'Nouvelles réservations, paiements encaissés, incidents et suivi de vos hébergements.';
    if (this.auth.hasRole('EQUIPE_TECHNIQUE')) return 'Incidents à traiter, interventions qui vous sont attribuées et clôtures enregistrées.';
    return 'Confirmations de réservation, paiements, colocations et suivi de vos signalements.';
  }

  roleName(r?: string | null): string {
    return r === 'PROPRIETAIRE' ? 'Propriétaire' : r === 'TECHNICIEN' ? 'Technicien' : r === 'CLIENT' ? 'Voyageur'
      : r === 'ORGANISATEUR' ? 'Créateur du séjour' : r === 'PARTICIPANT' ? 'Participant' : '—';
  }

  ngOnInit(): void { void this.load(); }
  ngOnDestroy(): void { cancelAnimationFrame(this.frame); clearTimeout(this.toastTimer); clearTimeout(this.partyTimer); }

  /** Lumière du bandeau : écoutée hors d'Angular pour ne pas recalculer la page à chaque mouvement de souris. */
  ngAfterViewInit(): void {
    const hero = this.host.nativeElement.querySelector<HTMLElement>('.hero');
    if (!hero) return;
    this.zone.runOutsideAngular(() => {
      hero.addEventListener('pointermove', e => {
        const box = hero.getBoundingClientRect();
        hero.style.setProperty('--mx', `${e.clientX - box.left}px`);
        hero.style.setProperty('--my', `${e.clientY - box.top}px`);
        hero.classList.add('lit');
      });
      hero.addEventListener('pointerleave', () => hero.classList.remove('lit'));
    });
  }

  /** Bouton Actualiser : recharge puis rejoue l'arrivée en cascade. */
  async refresh(): Promise<void> { await this.load(); if (!this.error) this.epoch++; }

  private party(): void {
    this.celebrate = true;
    clearTimeout(this.partyTimer);
    this.partyTimer = setTimeout(() => this.celebrate = false, 2300);
  }

  /** Chiffre affiché pendant le comptage au premier chargement. */
  up(value: number): number { return Math.round(value * this.progress); }
  get filterIndex(): number { return this.filters.findIndex(f => f.id === this.filter); }
  get selectedList(): AppNotification[] { return this.selected ? [this.selected] : []; }

  private countUp(): void {
    if (this.progress) return;
    if (document.hidden || window.matchMedia('(prefers-reduced-motion: reduce)').matches) { this.progress = 1; return; }
    const start = performance.now();
    const step = (now: number) => {
      const t = Math.min(Math.max((now - start) / 900, 0), 1);
      this.progress = 1 - Math.pow(1 - t, 3);
      if (t < 1) this.frame = requestAnimationFrame(step);
    };
    this.frame = requestAnimationFrame(step);
  }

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
  trackGroup = (_: number, g: Group): string => `${this.epoch}-${g.label}`;
  setFilter(f: Filter): void { this.filter = f; }
  resetFilters(): void { this.filter = 'all'; this.kind = ''; this.query = ''; }

  /** Ouvre le détail d'une notification et la marque comme lue. */
  toggle(n: AppNotification): void {
    this.openId = n.id;
    this.confirmId = null;
    if (!n.readAt) void this.markRead(n, true);
  }

  async load(): Promise<void> {
    this.loading = true; this.error = '';
    try {
      await this.auth.refresh();
      const res = await this.api.get<AppNotification[]>('/api/notifications');
      this.items = Array.isArray(res) ? res : [];
      this.emitUnread();
      this.countUp();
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
    if (this.unreadCount) { this.showToast('Certaines notifications n\u2019ont pas pu être marquées comme lues'); return; }
    this.party();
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

  async remove(n: AppNotification): Promise<void> {
    if (this.busy.has(n.id)) return;
    this.busy.add(n.id);
    try {
      await this.api.delete(`/api/notifications/${n.id}`);
      this.items = this.items.filter(x => x.id !== n.id);
      if (this.openId === n.id) this.openId = null;
      this.emitUnread();
      this.showToast('Notification supprimée');
    } catch { this.showToast('Échec : impossible de supprimer'); }
    finally { this.busy.delete(n.id); this.confirmId = null; }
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
