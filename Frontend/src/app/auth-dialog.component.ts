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
        <span class="cloud cloud-one"></span>
        <span class="cloud cloud-two"></span>
        <span class="glow glow-one"></span>
        <span class="glow glow-two"></span>
      </div>
      <section class="dialog" role="dialog" aria-modal="true" [attr.dir]="language === 'ar' ? 'rtl' : 'ltr'"
        [attr.aria-label]="mode === 'login' ? t('login') : t('register')"
        (click)="$event.stopPropagation()">
        <button class="close" type="button" [attr.aria-label]="t('close')" (click)="close.emit()">×</button>
        <div class="card-content">
          <div class="welcome">
            <label class="language">
              <span>{{t('language')}}</span>
              <select [(ngModel)]="language" [ngModelOptions]="{standalone:true}" [attr.aria-label]="t('language')">
                <option value="fr">Français</option>
                <option value="en">English</option>
                <option value="ar">العربية</option>
              </select>
            </label>
            <span class="eyebrow">{{t('passport')}}</span>
            <h1>{{mode === 'login' ? t('welcomeBack') : t('readyToGo')}}</h1>
            <p class="intro">
              {{mode === 'login' ? t('loginIntro') : t('registerIntro')}}
            </p>

            <form #form="ngForm" (ngSubmit)="submit(form)" novalidate>
              <div class="name-row" *ngIf="mode === 'register'">
                <label>{{t('firstName')}}
                  <input name="prenom" [(ngModel)]="prenom" required maxlength="100" autocomplete="given-name">
                </label>
                <label>{{t('lastName')}}
                  <input name="nom" [(ngModel)]="nom" required maxlength="100" autocomplete="family-name">
                </label>
              </div>
              <label>{{t('email')}}
                <input #emailField="ngModel" name="email" type="email" email [(ngModel)]="email" required maxlength="254"
                  autocomplete="email" placeholder="name@example.com">
                <small class="field-error" *ngIf="emailField.invalid && emailField.touched">{{t('invalidEmail')}}</small>
              </label>
              <label *ngIf="mode === 'register'">{{t('phone')}}
                <input name="telephone" type="tel" [(ngModel)]="telephone" maxlength="30" autocomplete="tel">
              </label>
              <label *ngIf="mode === 'register'">{{t('roleLabel')}}
                <select name="role" [(ngModel)]="role" required>
                  <option value="VOYAGEUR_ETUDIANT">{{t('roleTraveller')}}</option>
                  <option value="PROPRIETAIRE">{{t('roleOwner')}}</option>
                  <option value="EQUIPE_TECHNIQUE">{{t('roleTech')}}</option>
                </select>
              </label>
              <label>{{t('password')}}
                <span class="password-field">
                <input name="password" [type]="showPassword ? 'text' : 'password'" [(ngModel)]="password" required
                  [attr.minlength]="mode === 'register' ? 10 : null" maxlength="128"
                  [autocomplete]="mode === 'login' ? 'current-password' : 'new-password'"
                  placeholder="••••••••••">
                <button class="reveal-password" type="button" (click)="showPassword = !showPassword" [attr.aria-label]="showPassword ? t('hidePassword') : t('showPassword')">
                  {{showPassword ? t('hide') : t('show')}}
                </button>
                </span>
                <small class="password-rule" *ngIf="mode === 'register'" aria-live="polite"
                  [class.bad]="password && password.length < 10" [class.ok]="password.length >= 10">{{t('passwordRule')}}{{password && password.length < 10 ? ' (' + password.length + '/10)' : ''}}</small>
              </label>
              <label *ngIf="mode === 'register'">{{t('confirmPassword')}}
                <input name="confirmPassword" type="password" [(ngModel)]="confirmPassword" required minlength="10"
                  maxlength="128" autocomplete="new-password" placeholder="••••••••••">
                <small class="field-error" *ngIf="password.length >= 10 && confirmPassword && confirmPassword !== password">{{t('passwordMismatch')}}</small>
              </label>

              <p class="error" *ngIf="error" role="alert">{{error}}</p>
              <button class="submit" type="submit" [disabled]="busy || form.invalid">
                <span class="loading-spinner" *ngIf="busy" aria-hidden="true"></span>
                {{busy ? t('loading') : mode === 'login' ? t('loginButton') : t('registerButton')}}
                <span *ngIf="!busy" aria-hidden="true">+</span>
              </button>
            </form>

            <p class="switch">
              {{mode === 'login' ? t('newHere') : t('alreadyAccount')}}
              <button type="button" (click)="switchMode()">
                {{mode === 'login' ? t('createAccount') : t('login')}}
              </button>
            </p>
          </div>
          <aside class="postcard" [attr.aria-label]="t('postcardLabel')">
            <div class="stamp">
              <span>STAYEASY</span>
              <b>✦</b>
              <small>{{t('postcardStamp')}}</small>
            </div>
            <div class="postmark" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></div>
            <div class="postcard-copy">
              <span class="postcard-label">{{t('postcardTo')}}</span>
              <h2>{{t('postcardGreeting')}}</h2>
              <p>{{t('postcardLine1')}}<br>{{t('postcardLine2')}}<br>{{t('postcardLine3')}}</p>
              <span class="postcard-signature">{{t('postcardSignoff')}} <b>✦</b></span>
            </div>
            <div class="postcard-footer"><span>36° 48' N</span><span>{{t('postcardFooter')}}</span></div>
          </aside>
        </div>
      </section>
    </div>
  `,
  styles: [`
    :host{position:fixed;inset:0;z-index:1000}
    .backdrop{position:relative;isolation:isolate;display:grid;place-items:center;overflow:auto;min-height:100%;padding:32px;background:#1b0f29;animation:fade-in .28s ease-out}
    .backdrop::before{content:'';position:absolute;inset:-3%;z-index:-1;background:linear-gradient(100deg,#1b0f29e6 0%,#4a2766b3 42%,#1b0f2933 75%,#1b0f2966 100%),linear-gradient(0deg,#1b0f2999,transparent 40%),url('https://images.unsplash.com/photo-1523217582562-09d0def993a6?w=1800&q=75&auto=format&fit=crop');background-position:center;background-size:cover;transform:scale(1.04);animation:auth-photo-drift 26s ease-in-out infinite alternate;will-change:transform}
    .scenery{position:absolute;inset:0;z-index:-1;overflow:hidden}
    .scenery::before{content:'';position:absolute;inset:-25%;background:radial-gradient(ellipse at 18% 18%,#9b5fb080,transparent 36%),radial-gradient(ellipse at 82% 25%,#5fd0cd70,transparent 34%),radial-gradient(ellipse at 55% 78%,#2a9d9f70,transparent 42%)}
    .cloud{position:absolute;width:75px;height:20px;border-radius:50%;background:#e3f4f4;opacity:.72}
    .cloud-one{top:17%;left:13%;animation:cloud-float 12s ease-in-out infinite alternate}
    .cloud-two{top:23%;right:12%;transform:scale(.75);animation:cloud-float 16s ease-in-out infinite alternate-reverse}
    .glow{position:absolute;width:clamp(170px,24vw,340px);aspect-ratio:1;border-radius:50%;opacity:.48;filter:blur(1px);animation:glow-float 14s ease-in-out infinite alternate}
    .glow-one{top:8%;left:24%;background:radial-gradient(circle,#9b5fb080 0,transparent 70%)}
    .glow-two{right:18%;bottom:22%;background:radial-gradient(circle,#5fd0cd80 0,transparent 70%);animation-delay:-7s}
    .dialog{position:relative;width:min(100%,900px);max-height:calc(100vh - 48px);overflow:auto;border:1px solid #fff9;border-radius:12px;background:#fffdf7;box-shadow:0 22px 65px #21133266;animation:card-in .38s cubic-bezier(.2,.8,.2,1)}
    .card-content{display:grid;grid-template-columns:minmax(0,1.08fr) minmax(270px,.92fr);min-height:475px}
    .welcome{position:relative;padding:50px 48px 32px}
    .close{position:absolute;top:13px;right:17px;z-index:2;border:0;background:transparent;color:#75677b;font-size:27px;line-height:1;cursor:pointer}
    .language{position:absolute;top:18px;left:48px;display:flex;align-items:center;gap:7px;color:#796e7e;font-size:11px}
    .language select{max-width:116px;padding:5px 8px;border:1px solid #e5dce9;border-radius:999px;background:#fffdf7;color:#514657;font:inherit;cursor:pointer}
    .eyebrow{display:block;margin-top:8px;color:#887294;font-size:9px;font-weight:800;letter-spacing:.17em}
    h1{margin:8px 0 5px;color:#33223f;font-family:Georgia,serif;font-size:30px;font-style:italic}
    .intro{margin:0 0 22px;color:#827889;font-size:12px}
    form{display:grid;gap:12px}
    label{display:grid;gap:5px;color:#514657;font-size:10px;font-weight:700}
    input{box-sizing:border-box;width:100%;padding:9px 11px;border:1px solid #dcd5df;border-radius:2px;background:#f8fbfa;color:#34283b;font:inherit;font-size:12px;font-weight:400;outline:none}
    input:focus{border-color:#66a9a9;box-shadow:0 0 0 2px #66a9a922}
    input::placeholder{color:#a59ba7}
    form select{box-sizing:border-box;width:100%;padding:9px 11px;border:1px solid #dcd5df;border-radius:2px;background:#f8fbfa;color:#34283b;font:inherit;font-size:12px;font-weight:400;outline:none;cursor:pointer}
    form select:focus{border-color:#66a9a9;box-shadow:0 0 0 2px #66a9a922}
    .password-field{position:relative;display:block}
    .password-field input{padding-right:60px}
    .reveal-password{position:absolute;top:50%;right:9px;transform:translateY(-50%);border:0;background:transparent;color:#684782;font:inherit;font-size:10px;font-weight:800;cursor:pointer}
    .name-row{display:grid;grid-template-columns:1fr 1fr;gap:10px}
    .submit{display:flex;align-items:center;justify-content:center;gap:9px;margin-top:4px;padding:13px 18px;border:0;border-radius:5px;background:linear-gradient(100deg,#573183,#9152a2);color:#fff;font:inherit;font-size:10px;font-weight:900;letter-spacing:.14em;cursor:pointer}
    .submit span{font-size:15px}
    .submit:disabled{opacity:.58;cursor:not-allowed}
    .submit:not(:disabled):hover{transform:translateY(-2px);box-shadow:0 8px 18px #57318335}
    .submit{transition:transform .2s,box-shadow .2s}
    .loading-spinner{width:13px;height:13px;border:2px solid #ffffff70;border-top-color:#fff;border-radius:50%;animation:spin .7s linear infinite}
    .error{margin:0;color:#a52a3a;font-size:12px}
    .password-rule{color:#796e7e;font-size:10px;font-weight:600}
    .password-rule.bad{color:#a52a3a}
    .password-rule.ok{color:#1f7d7f}
    .field-error{color:#a52a3a;font-size:10px;font-weight:600}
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
    @keyframes fade-in{from{opacity:0}to{opacity:1}}
    @keyframes card-in{from{opacity:0;transform:translateY(16px) scale(.985)}to{opacity:1;transform:none}}
    @keyframes auth-photo-drift{from{transform:scale(1.04) translateX(-.4%)}to{transform:scale(1.1) translateX(.4%)}}
    @keyframes cloud-float{to{translate:35px 8px}}
    @keyframes glow-float{to{translate:18px -24px;scale:1.12}}
    @keyframes spin{to{transform:rotate(360deg)}}
    @media(prefers-reduced-motion:reduce){.backdrop,.backdrop::before,.dialog,.cloud,.glow,.scenery::before,.loading-spinner{animation:none;will-change:auto}}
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
  role: 'VOYAGEUR_ETUDIANT' | 'PROPRIETAIRE' | 'EQUIPE_TECHNIQUE' = 'VOYAGEUR_ETUDIANT';
  @Input() error = '';
  busy = false;
  showPassword = false;
  language: 'fr' | 'en' | 'ar' = 'fr';

  private readonly translations: Record<'fr' | 'en' | 'ar', Record<string, string>> = {
    fr: {
      login: 'Se connecter', register: 'Créer un compte', close: 'Fermer', language: 'Langue',
      passport: 'PASSEPORT STAYEASY', welcomeBack: 'Bienvenue à bord !', readyToGo: 'Prêt(e) au départ ?',
      loginIntro: 'Connectez-vous pour retrouver vos séjours.',
      registerIntro: 'Créez votre compte et préparez votre prochaine escapade.',
      firstName: 'Votre prénom', lastName: 'Votre nom', email: 'Votre adresse e-mail',
      phone: 'Votre numéro de téléphone', password: 'Votre mot de passe',
      confirmPassword: 'Confirmez votre mot de passe', loginButton: 'EMBARQUER',
      registerButton: 'CRÉER MON PASSEPORT', loading: 'Veuillez patienter…',
      newHere: 'Première escale chez nous ?', alreadyAccount: 'Vous avez déjà votre passeport ?',
      createAccount: 'Créer mon compte StayEasy', show: 'Voir', hide: 'Masquer',
      showPassword: 'Afficher le mot de passe', hidePassword: 'Masquer le mot de passe',
      postcardLabel: 'Bienvenue chez StayEasy', postcardStamp: 'PASSEPORT VOYAGEUR',
      postcardTo: 'À l’attention de', postcardGreeting: 'Chers voyageurs,',
      postcardLine1: 'Maisons d’hôtes & cabanes', postcardLine2: 'Colocations & belles rencontres',
      postcardLine3: 'Escapades en Tunisie', postcardSignoff: 'On vous attend !',
      postcardFooter: 'STAYEASY · TUNISIE', passwordRule: '10 caractères minimum', passwordMismatch: 'Les mots de passe ne correspondent pas.',
      unexpected: 'Une erreur est survenue.',
      invalidEmail: 'Saisissez une adresse e-mail valide.',
      serviceTimeout: 'Le service met trop de temps à répondre. Réessayez dans un instant.',
      serviceUnavailable: 'Le service User est indisponible. Vérifiez que l’API Gateway est démarrée.',
      invalidCredentials: 'Adresse e-mail ou mot de passe incorrect.',
      duplicateEmail: 'Cette adresse e-mail est déjà utilisée.',
      roleLabel: 'Je m’inscris en tant que', roleTraveller: 'Voyageur / Étudiant',
      roleOwner: 'Propriétaire', roleTech: 'Équipe technique',
    },
    en: {
      login: 'Sign in', register: 'Create account', close: 'Close', language: 'Language',
      passport: 'STAYEASY PASSPORT', welcomeBack: 'Welcome aboard!', readyToGo: 'Ready to set off?',
      loginIntro: 'Sign in to find your stays.',
      registerIntro: 'Create your account and plan your next getaway.',
      firstName: 'First name', lastName: 'Last name', email: 'Email address',
      phone: 'Phone number', password: 'Password', confirmPassword: 'Confirm your password',
      loginButton: 'SIGN IN', registerButton: 'CREATE MY ACCOUNT', loading: 'Please wait…',
      newHere: 'First time here?', alreadyAccount: 'Already have an account?',
      createAccount: 'Create your StayEasy account', show: 'Show', hide: 'Hide',
      showPassword: 'Show password', hidePassword: 'Hide password',
      postcardLabel: 'Welcome to StayEasy', postcardStamp: 'TRAVELLER PASSPORT',
      postcardTo: 'Dear', postcardGreeting: 'Dear travellers,',
      postcardLine1: 'Guest houses & cabins', postcardLine2: 'Shared stays & new friends',
      postcardLine3: 'Getaways in Tunisia', postcardSignoff: 'We look forward to seeing you!',
      postcardFooter: 'STAYEASY · TUNISIA', passwordRule: 'At least 10 characters', passwordMismatch: 'Passwords do not match.',
      unexpected: 'Something went wrong.',
      invalidEmail: 'Enter a valid email address.',
      serviceTimeout: 'The service is taking too long to respond. Please try again.',
      serviceUnavailable: 'The User service is unavailable. Check that the API Gateway is running.',
      invalidCredentials: 'Email address or password is incorrect.',
      duplicateEmail: 'This email address is already in use.',
      roleLabel: 'I am signing up as', roleTraveller: 'Traveller / Student',
      roleOwner: 'Owner', roleTech: 'Technical team',
    },
    ar: {
      login: 'تسجيل الدخول', register: 'إنشاء حساب', close: 'إغلاق', language: 'اللغة',
      passport: 'جواز سفر STAYEASY', welcomeBack: 'مرحبًا بعودتك!', readyToGo: 'هل أنت مستعد للانطلاق؟',
      loginIntro: 'سجّل الدخول للاطلاع على إقاماتك.',
      registerIntro: 'أنشئ حسابك واستعد لرحلتك القادمة.',
      firstName: 'الاسم الأول', lastName: 'اسم العائلة', email: 'البريد الإلكتروني',
      phone: 'رقم الهاتف', password: 'كلمة المرور', confirmPassword: 'تأكيد كلمة المرور',
      loginButton: 'تسجيل الدخول', registerButton: 'إنشاء حسابي', loading: 'يرجى الانتظار…',
      newHere: 'أول زيارة لك؟', alreadyAccount: 'لديك حساب بالفعل؟',
      createAccount: 'إنشاء حساب StayEasy', show: 'إظهار', hide: 'إخفاء',
      showPassword: 'إظهار كلمة المرور', hidePassword: 'إخفاء كلمة المرور',
      postcardLabel: 'مرحبًا بك في StayEasy', postcardStamp: 'جواز سفر المسافر',
      postcardTo: 'إلى', postcardGreeting: 'أعزائي المسافرين،',
      postcardLine1: 'بيوت ضيافة وأكواخ', postcardLine2: 'إقامات مشتركة ولقاءات جميلة',
      postcardLine3: 'رحلات في تونس', postcardSignoff: 'نتطلع إلى لقائكم!',
      postcardFooter: 'STAYEASY · تونس', passwordRule: '10 أحرف على الأقل', passwordMismatch: 'كلمتا المرور غير متطابقتين.',
      unexpected: 'حدث خطأ ما.',
      invalidEmail: 'أدخل عنوان بريد إلكتروني صالحًا.',
      serviceTimeout: 'الخدمة تستغرق وقتًا طويلًا للرد. حاول مرة أخرى.',
      serviceUnavailable: 'خدمة المستخدم غير متاحة. تحقق من تشغيل بوابة API.',
      invalidCredentials: 'البريد الإلكتروني أو كلمة المرور غير صحيحة.',
      duplicateEmail: 'عنوان البريد الإلكتروني مستخدم بالفعل.',
      roleLabel: 'أسجّل بصفتي', roleTraveller: 'مسافر / طالب',
      roleOwner: 'مالك', roleTech: 'الفريق التقني',
    },
  };

  constructor(private auth: AuthService) {}

  t(key: string): string {
    return this.translations[this.language][key] ?? key;
  }

  switchMode(): void {
    this.error = '';
    this.modeChange.emit(this.mode === 'login' ? 'register' : 'login');
  }

  async submit(form: NgForm): Promise<void> {
    if (form.invalid || this.busy) return;
    this.error = '';
    if (this.mode === 'register' && this.password !== this.confirmPassword) {
      this.error = this.t('passwordMismatch');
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
          role: this.role,
        });
      }
      this.signedIn.emit();
    } catch (error) {
      const message = error instanceof Error ? error.message : '';
      this.error = message === 'AUTH_TIMEOUT' ? this.t('serviceTimeout')
        : message === 'AUTH_UNAVAILABLE' ? this.t('serviceUnavailable')
          : message === 'Adresse e-mail ou mot de passe incorrect.' ? this.t('invalidCredentials')
            : message === 'Cette adresse e-mail est déjà utilisée.' ? this.t('duplicateEmail')
          : message || this.t('unexpected');
    } finally {
      this.busy = false;
    }
  }
}
