import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, NgForm } from '@angular/forms';
import { AuthService } from './auth.service';

export type AuthMode = 'login' | 'register';

@Component({
  selector: 'app-auth-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="backdrop" (click)="close.emit()">
      <div class="scenery" aria-hidden="true">
        <span class="wave wave-back"></span>
        <span class="wave wave-middle"></span>
        <span class="wave wave-front"></span>
        <span class="cloud cloud-one"></span>
        <span class="cloud cloud-two"></span>
        <span class="tree tree-one"></span>
        <span class="tree tree-two"></span>
      </div>
      <section class="dialog" role="dialog" aria-modal="true"
        [attr.aria-label]="mode === 'login' ? 'Se connecter' : 'Créer un compte'"
        (click)="$event.stopPropagation()">
        <button class="close" type="button" aria-label="Fermer" (click)="close.emit()">×</button>
        <div class="card-content">
          <div class="welcome">
            <div class="language">Français <span aria-hidden="true">⌄</span></div>
            <span class="eyebrow">PASSEPORT STAYEASY</span>
            <h1>{{mode === 'login' ? 'Bienvenue à bord !' : 'Prêt(e) au départ ?'}}</h1>
            <p class="intro">
              {{mode === 'login'
                ? 'Connectez-vous pour retrouver vos séjours.'
                : 'Créez votre compte et préparez votre prochaine escapade.'}}
            </p>

            <form #form="ngForm" (ngSubmit)="submit(form)" novalidate>
              <div class="name-row" *ngIf="mode === 'register'">
                <label>Votre prénom
                  <input name="prenom" [(ngModel)]="prenom" required maxlength="100" autocomplete="given-name">
                </label>
                <label>Votre nom
                  <input name="nom" [(ngModel)]="nom" required maxlength="100" autocomplete="family-name">
                </label>
              </div>
              <label>Votre adresse e-mail
                <input name="email" type="email" [(ngModel)]="email" required maxlength="254"
                  autocomplete="email" placeholder="nom@exemple.com">
              </label>
              <label *ngIf="mode === 'register'">Votre numéro de téléphone
                <input name="telephone" type="tel" [(ngModel)]="telephone" maxlength="30" autocomplete="tel">
              </label>
              <label>Votre mot de passe
                <input name="password" type="password" [(ngModel)]="password" required minlength="10" maxlength="128"
                  [autocomplete]="mode === 'login' ? 'current-password' : 'new-password'"
                  placeholder="••••••••••">
              </label>
              <label *ngIf="mode === 'register'">Confirmez votre mot de passe
                <input name="confirmPassword" type="password" [(ngModel)]="confirmPassword" required minlength="10"
                  maxlength="128" autocomplete="new-password" placeholder="••••••••••">
              </label>

              <p class="error" *ngIf="error" role="alert">{{error}}</p>
              <button class="submit" type="submit" [disabled]="busy || form.invalid">
                {{busy ? 'Embarquement…' : mode === 'login' ? 'EMBARQUER' : 'CRÉER MON PASSEPORT'}}
                <span aria-hidden="true">+</span>
              </button>
            </form>

            <p class="switch">
              {{mode === 'login' ? 'Première escale chez nous ?' : 'Vous avez déjà votre passeport ?'}}
              <button type="button" (click)="switchMode()">
                {{mode === 'login' ? 'Créez mon passeport StayEasy' : 'Se connecter'}}
              </button>
            </p>
          </div>
          <aside class="postcard" aria-label="Bienvenue chez StayEasy">
            <div class="stamp">
              <span>STAYEASY</span>
              <b>✦</b>
              <small>PASSEPORT<br>VOYAGEUR</small>
            </div>
            <div class="postmark" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></div>
            <div class="postcard-copy">
              <span class="postcard-label">À l’attention de</span>
              <h2>Mes chers voyageurs,</h2>
              <p>Maisons d’hôtes & cabanes<br>Colocations & belles rencontres<br>Escapades en Tunisie</p>
              <span class="postcard-signature">On vous attend ! <b>✦</b></span>
            </div>
            <div class="postcard-footer"><span>36° 48' N</span><span>STAYEASY · TUNISIE</span></div>
          </aside>
        </div>
      </section>
    </div>
  `,
  styles: [`
    :host{position:fixed;inset:0;z-index:1000}
    .backdrop{position:relative;isolation:isolate;display:grid;place-items:center;overflow:auto;min-height:100%;padding:32px;background:linear-gradient(125deg,#512c7f 0%,#8d4a9b 48%,#ed957d 100%)}
    .scenery{position:absolute;inset:0;z-index:-1;overflow:hidden}
    .wave{position:absolute;left:-12%;width:124%;border-radius:50% 50% 0 0/25% 25% 0 0}
    .wave-back{bottom:17%;height:28%;background:#db66a4;transform:rotate(-7deg)}
    .wave-middle{bottom:-2%;height:35%;background:#24aaa9;transform:rotate(5deg)}
    .wave-front{bottom:-29%;height:43%;background:linear-gradient(110deg,#168c9b,#43c5b0);transform:rotate(-4deg)}
    .cloud{position:absolute;width:75px;height:20px;border-radius:50%;background:#f8e9f4;opacity:.65}
    .cloud-one{top:17%;left:13%}.cloud-two{top:23%;right:12%;transform:scale(.75)}
    .tree{position:absolute;bottom:15%;width:3px;height:65px;background:#292445;transform:rotate(5deg)}
    .tree:before{content:'';position:absolute;left:-18px;top:-11px;width:40px;height:30px;border-radius:50%;background:#4b6d59}
    .tree-one{left:10%;height:54px}.tree-two{right:11%;height:76px;transform:rotate(-7deg)}
    .dialog{position:relative;width:min(100%,900px);max-height:calc(100vh - 48px);overflow:auto;border:1px solid #fff9;border-radius:5px;background:#fffdf7;box-shadow:0 22px 65px #21133266}
    .card-content{display:grid;grid-template-columns:minmax(0,1.08fr) minmax(270px,.92fr);min-height:475px}
    .welcome{position:relative;padding:50px 48px 32px}
    .close{position:absolute;top:13px;right:17px;z-index:2;border:0;background:transparent;color:#75677b;font-size:27px;line-height:1;cursor:pointer}
    .language{position:absolute;top:22px;left:48px;color:#796e7e;font-size:11px}
    .language span{margin-left:3px}
    .eyebrow{display:block;margin-top:8px;color:#887294;font-size:9px;font-weight:800;letter-spacing:.17em}
    h1{margin:8px 0 5px;color:#33223f;font-family:Georgia,serif;font-size:30px;font-style:italic}
    .intro{margin:0 0 22px;color:#827889;font-size:12px}
    form{display:grid;gap:12px}
    label{display:grid;gap:5px;color:#514657;font-size:10px;font-weight:700}
    input{box-sizing:border-box;width:100%;padding:9px 11px;border:1px solid #dcd5df;border-radius:2px;background:#f8fbfa;color:#34283b;font:inherit;font-size:12px;font-weight:400;outline:none}
    input:focus{border-color:#66a9a9;box-shadow:0 0 0 2px #66a9a922}
    input::placeholder{color:#a59ba7}
    .name-row{display:grid;grid-template-columns:1fr 1fr;gap:10px}
    .submit{display:flex;align-items:center;justify-content:center;gap:9px;margin-top:4px;padding:13px 18px;border:0;border-radius:5px;background:linear-gradient(100deg,#573183,#9152a2);color:#fff;font:inherit;font-size:10px;font-weight:900;letter-spacing:.14em;cursor:pointer}
    .submit span{font-size:15px}
    .submit:disabled{opacity:.58;cursor:wait}
    .error{margin:0;color:#a52a3a;font-size:12px}
    .switch{display:flex;flex-wrap:wrap;gap:4px;margin:17px 0 0;color:#8a808c;font-size:10px}
    .switch button{padding:0;border:0;background:none;color:#428a91;font:inherit;font-weight:800;text-decoration:underline;cursor:pointer}
    .postcard{position:relative;display:flex;flex-direction:column;justify-content:center;overflow:hidden;padding:44px 34px 32px;border-left:1px solid #eee8dc;background:repeating-linear-gradient(0deg,#fffdf7,#fffdf7 31px,#f6f1e8 32px)}
    .stamp{position:absolute;top:25px;right:27px;display:grid;place-items:center;width:71px;height:83px;border:1px solid #8e75a0;outline:1px dashed #8e75a0;outline-offset:-5px;color:#684782;transform:rotate(5deg)}
    .stamp span{font-size:8px;font-weight:900;letter-spacing:.12em}
    .stamp b{font-size:23px;line-height:1}
    .stamp small{text-align:center;font-size:6px;line-height:1.35;letter-spacing:.1em}
    .postmark{position:absolute;top:49px;right:112px;display:grid;gap:4px;width:83px;transform:rotate(-9deg)}
    .postmark i{height:1px;background:#9d8da4;opacity:.6}
    .postcard-copy{margin-top:38px;color:#5a4b60}
    .postcard-label{font-size:10px;font-style:italic}
    .postcard h2{margin:8px 0 12px;color:#3e2d4d;font-family:Georgia,serif;font-size:22px;font-style:italic}
    .postcard-copy p{color:#776c7b;font-size:12px;line-height:2}
    .postcard-signature{display:block;margin-top:20px;color:#79528d;font-family:Georgia,serif;font-size:18px;font-style:italic}
    .postcard-signature b{color:#d79078}
    .postcard-footer{display:flex;justify-content:space-between;margin-top:auto;padding-top:18px;border-top:1px solid #e9e1d8;color:#9a8d9d;font-size:7px;letter-spacing:.1em}
    @media(max-width:680px){
      .backdrop{padding:14px}
      .dialog{max-height:calc(100vh - 28px)}
      .card-content{grid-template-columns:1fr}
      .welcome{padding:48px 27px 24px}
      .language{left:27px}
      .postcard{display:none}
      h1{font-size:27px}
    }
    @media(max-width:390px){.name-row{grid-template-columns:1fr}}
  `],
})
export class AuthDialogComponent {
  @Input() mode: AuthMode = 'login';
  @Output() modeChange = new EventEmitter<AuthMode>();
  @Output() close = new EventEmitter<void>();
  @Output() signedIn = new EventEmitter<void>();

  email = '';
  password = '';
  confirmPassword = '';
  nom = '';
  prenom = '';
  telephone = '';
  error = '';
  busy = false;

  constructor(private auth: AuthService) {}

  switchMode(): void {
    this.error = '';
    this.modeChange.emit(this.mode === 'login' ? 'register' : 'login');
  }

  async submit(form: NgForm): Promise<void> {
    if (form.invalid || this.busy) return;
    this.error = '';
    if (this.mode === 'register' && this.password !== this.confirmPassword) {
      this.error = 'Les mots de passe ne correspondent pas.';
      return;
    }

    this.busy = true;
    try {
      if (this.mode === 'login') {
        await this.auth.login(this.email.trim(), this.password);
      } else {
        await this.auth.register({
          email: this.email.trim(),
          password: this.password,
          nom: this.nom.trim(),
          prenom: this.prenom.trim(),
          telephone: this.telephone.trim(),
        });
      }
      this.signedIn.emit();
    } catch (error) {
      this.error = error instanceof Error ? error.message : 'Une erreur est survenue.';
    } finally {
      this.busy = false;
    }
  }
}
