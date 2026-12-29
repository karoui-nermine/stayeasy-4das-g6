import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';

export interface UserProfile {
  id: number;
  keycloakId?: string | null;
  nom: string | null;
  prenom: string | null;
  email: string | null;
  telephone: string | null;
  role: string;
  statut: string;
  dateInscription: string | null;
}

@Component({
  selector: 'app-user-profile',
  standalone: true,
  imports: [CommonModule],
  template: `
    <section class="profile-page">
      <header class="profile-hero">
        <div class="hero-orb" aria-hidden="true"></div>
        <span class="eyebrow">ESPACE PERSONNEL</span>
        <h2>Mon profil</h2>
        <p>Vos informations de compte StayEasy.</p>
        <span class="hero-icon" aria-hidden="true">✦</span>
      </header>

      <div class="profile-card" *ngIf="profile; else profileState">
        <div class="identity">
          <div class="avatar">{{initials}}</div>
          <div class="identity-text">
            <h3>{{fullName}}</h3>
            <span class="role">{{roleLabel}}</span>
          </div>
          <span class="status" [class.inactive]="profile.statut !== 'ACTIF'">
            <i></i>{{profile.statut === 'ACTIF' ? 'Compte actif' : profile.statut}}
          </span>
        </div>

        <div class="details">
          <article>
            <span class="detail-icon">✉</span>
            <div><small>Adresse e-mail</small><b>{{profile.email || 'Non renseignée'}}</b></div>
          </article>
          <article>
            <span class="detail-icon">⌕</span>
            <div><small>Téléphone</small><b>{{profile.telephone || 'Non renseigné'}}</b></div>
          </article>
          <article>
            <span class="detail-icon">♙</span>
            <div><small>Nom d’utilisateur</small><b>{{authUsername}}</b></div>
          </article>
          <article>
            <span class="detail-icon">▦</span>
            <div><small>Membre depuis</small><b>{{profile.dateInscription ? (profile.dateInscription | date:'d MMMM y') : '—'}}</b></div>
          </article>
        </div>

        <p class="note">Ces informations sont associées à votre compte sécurisé.</p>
      </div>

      <ng-template #profileState>
        <div class="state-card" role="status">
          <span class="spinner" *ngIf="loading"></span>
          <b>{{loading ? 'Chargement de votre profil…' : 'Profil non disponible'}}</b>
          <p *ngIf="error">{{error}}</p>
          <button *ngIf="!loading" type="button" (click)="retry.emit()">Réessayer</button>
        </div>
      </ng-template>
    </section>
  `,
  styles: [`
    :host{display:block;color:var(--ink,#17111f)}
    .profile-page{display:grid;gap:22px;max-width:1000px}
    .profile-hero{position:relative;overflow:hidden;padding:32px 36px;border-radius:24px;color:#fff;background:linear-gradient(120deg,#251235,#563174 68%,#257e80)}
    .hero-orb{position:absolute;width:260px;height:260px;right:9%;top:-180px;border-radius:50%;background:#c386d7;filter:blur(70px);opacity:.65}
    .eyebrow{font-size:11px;font-weight:800;letter-spacing:.15em;color:#d9c6e7}
    .profile-hero h2{position:relative;margin:10px 0 5px;font-size:30px}
    .profile-hero p{position:relative;margin:0;color:#ffffffc2}
    .hero-icon{position:absolute;right:38px;bottom:15px;font-size:84px;line-height:1;color:#ffffff25}
    .profile-card,.state-card{padding:28px;border:1px solid var(--line,#ece7f1);border-radius:24px;background:#fff;box-shadow:0 12px 30px #4a27660d}
    .identity{display:flex;align-items:center;gap:17px;padding-bottom:24px;border-bottom:1px solid var(--line,#ece7f1)}
    .avatar{display:grid;flex:0 0 70px;width:70px;height:70px;place-items:center;border-radius:22px;background:linear-gradient(135deg,#9b5fb0,#4a2766);color:#fff;font-size:25px;font-weight:800}
    .identity-text{flex:1;min-width:0}
    .identity h3{margin:0 0 7px;font-size:22px;overflow-wrap:anywhere}
    .role{display:inline-flex;padding:5px 11px;border-radius:999px;background:var(--orchid-soft,#f3ecf8);color:var(--violet,#4a2766);font-size:12px;font-weight:700}
    .status{display:inline-flex;align-items:center;gap:7px;padding:7px 11px;border-radius:999px;background:#e3f4f4;color:#237d76;font-size:12px;font-weight:700}
    .status i{width:7px;height:7px;border-radius:50%;background:#2a9d9f}
    .status.inactive{background:#fff1e8;color:#a95b27}
    .status.inactive i{background:#d9851a}
    .details{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:18px;padding:24px 0}
    .details article{display:flex;align-items:center;gap:13px;min-width:0}
    .detail-icon{display:grid;flex:0 0 42px;width:42px;height:42px;place-items:center;border-radius:14px;background:#f5f0f8;color:var(--violet,#4a2766);font-size:20px}
    .details article div{display:grid;gap:4px;min-width:0}
    .details small{color:var(--text-soft,#8d859a);font-size:12px}
    .details b{overflow-wrap:anywhere;font-size:14px}
    .note{margin:0;padding-top:17px;border-top:1px solid var(--line,#ece7f1);color:var(--text-soft,#8d859a);font-size:12px}
    .state-card{display:grid;justify-items:center;gap:10px;min-height:220px;text-align:center}
    .state-card p{max-width:560px;margin:0;color:var(--text-soft,#8d859a)}
    .state-card button{padding:10px 16px;border:0;border-radius:999px;background:var(--violet,#4a2766);color:#fff;font:inherit;font-weight:700;cursor:pointer}
    .spinner{width:28px;height:28px;border:3px solid #e8deee;border-top-color:var(--violet,#4a2766);border-radius:50%;animation:spin .8s linear infinite}
    @keyframes spin{to{transform:rotate(360deg)}}
    @media(max-width:620px){.profile-hero{padding:25px}.profile-card{padding:20px}.identity{flex-wrap:wrap}.status{margin-left:87px}.details{grid-template-columns:1fr}}
    @media(prefers-reduced-motion:reduce){.spinner{animation:none}}
  `],
})
export class UserProfileComponent {
  @Input() profile: UserProfile | null = null;
  @Input() loading = false;
  @Input() error = '';
  @Input() authUsername = '';
  @Output() retry = new EventEmitter<void>();

  get fullName(): string {
    const name = `${this.profile?.prenom ?? ''} ${this.profile?.nom ?? ''}`.trim();
    return name || this.authUsername || 'Utilisateur StayEasy';
  }

  get initials(): string {
    return this.fullName.split(/\s+/).slice(0, 2).map(part => part.charAt(0)).join('').toUpperCase();
  }

  get roleLabel(): string {
    switch (this.profile?.role) {
      case 'ADMIN': return 'Administrateur';
      case 'PROPRIETAIRE': return 'Propriétaire';
      case 'EQUIPE_TECHNIQUE': return 'Équipe technique';
      case 'VOYAGEUR_ETUDIANT': return 'Voyageur / Étudiant';
      default: return 'Utilisateur';
    }
  }
}
