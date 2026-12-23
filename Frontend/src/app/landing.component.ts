import { AfterViewInit, Component, ElementRef, EventEmitter, OnDestroy, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { PromotionService } from './promotion.service';

/** Photo Unsplash (licence Unsplash, usage libre) redimensionnée par le CDN. */
const img = (id: string, w = 1200) => `https://images.unsplash.com/photo-${id}?w=${w}&q=75&auto=format&fit=crop`;

interface Stay { name: string; place: string; kind: string; price: number; rating: number; img: string; tag?: string; liked?: boolean; }
interface Destination { name: string; hint: string; count: number; img: string; }

/**
 * Page d'accueil publique affichée aux visiteurs non connectés, avant l'authentification StayEasy.
 * Tous les boutons d'action (rechercher, réserver, rejoindre…) envoient vers la connexion / l'inscription.
 */
@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
  <div class="lp">
    <!-- ================= Navigation ================= -->
    <nav class="nav" [class.solid]="scrolled">
      <a class="logo" href="#top"><span class="logo-img"></span>StayEasy</a>
      <div class="links">
        <a href="#destinations">Destinations</a>
        <a href="#sejours">Séjours</a>
        <a href="#roue">Jeu</a>
        <a href="#comment">Comment ça marche</a>
      </div>
      <div class="nav-cta">
        <button class="ghost" (click)="loginRequested.emit()">Se connecter</button>
        <button class="pill" (click)="registerRequested.emit()">Créer un compte</button>
      </div>
    </nav>

    <!-- ================= Héros ================= -->
    <header class="hero" id="top">
      <div class="hero-bg">
        <img *ngFor="let h of heroImgs; let i = index" [src]="h" alt="" [class.on]="i === heroIndex" />
      </div>
      <div class="hero-shade"></div>
      <span class="bubble b1"></span><span class="bubble b2"></span><span class="bubble b3"></span>

      <div class="hero-inner">
        <span class="kicker"><i></i>Maisons d'hôtes · Colocation · Bien-être en Tunisie</span>
        <h1>Votre prochaine escapade<br>
          <span class="rotator"><span *ngFor="let w of words; let i = index" [class.on]="i === wordIndex">{{w}}</span></span>
        </h1>
        <p>Des lieux calmes, des hôtes chaleureux et des voyageurs avec qui partager le séjour. Réservez en quelques clics.</p>

        <form class="search" (ngSubmit)="loginRequested.emit()">
          <label><span>Destination</span>
            <select [(ngModel)]="where" name="where"><option *ngFor="let d of destinations">{{d.name}}</option></select></label>
          <label><span>Arrivée</span><input type="date" [(ngModel)]="from" name="from"></label>
          <label><span>Voyageurs</span>
            <span class="stepper">
              <button type="button" (click)="guests = guests > 1 ? guests - 1 : 1" aria-label="Moins">−</button>
              <b>{{guests}}</b>
              <button type="button" (click)="guests = guests < 12 ? guests + 1 : 12" aria-label="Plus">+</button>
            </span></label>
          <button class="go" type="submit">
            <svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>Rechercher
          </button>
        </form>

        <div class="stats">
          <div><b>{{counter.stays}}+</b><small>maisons d'hôtes</small></div>
          <div><b>{{counter.travellers}}+</b><small>voyageurs heureux</small></div>
          <div><b>4,9<em>★</em></b><small>note moyenne</small></div>
        </div>
      </div>

      <!-- cartes flottantes -->
      <div class="float f1"><span class="fi ok">✓</span><span><b>Réservation confirmée</b><small>Dar El Bahr · il y a 2 min</small></span></div>
      <div class="float f2"><span class="avs"><i>L</i><i>S</i><i>M</i></span><span><b>+3 colocataires</b><small>Nature Escape · Aïn Draham</small></span></div>

      <a class="scroll-hint" href="#destinations" aria-label="Descendre"><span></span></a>
    </header>

    <!-- ================= Destinations ================= -->
    <section class="sec" id="destinations">
      <div class="sec-head reveal">
        <span class="eyebrow">Où partir ?</span>
        <h2>Des destinations pour <em>chaque envie</em></h2>
        <p>De la mer turquoise au calme du désert, choisissez l'ambiance de votre séjour.</p>
      </div>
      <div class="dest-grid">
        <button *ngFor="let d of destinations; let i = index" class="dest reveal" [class.big]="i === 0" [style.transition-delay.ms]="i * 90" (click)="loginRequested.emit()">
          <img [src]="d.img" [alt]="d.name" loading="lazy">
          <span class="dest-info"><b>{{d.name}}</b><small>{{d.hint}}</small></span>
          <span class="dest-count">{{d.count}} séjours</span>
        </button>
      </div>
    </section>

    <!-- ================= Séjours ================= -->
    <section class="sec alt" id="sejours">
      <div class="sec-head reveal">
        <span class="eyebrow">Coups de cœur</span>
        <h2>Les séjours que nos voyageurs <em>adorent</em></h2>
      </div>
      <div class="filters reveal">
        <button *ngFor="let f of filters" [class.on]="f === filter" (click)="filter = f">{{f}}</button>
      </div>
      <div class="stays">
        <article *ngFor="let s of filteredStays; let i = index" class="stay reveal in" [style.animation-delay.ms]="i * 80">
          <div class="stay-img">
            <img [src]="s.img" [alt]="s.name" loading="lazy">
            <span class="tag" *ngIf="s.tag">{{s.tag}}</span>
            <button class="heart" [class.on]="s.liked" (click)="like(s, $event)" [attr.aria-label]="s.liked ? 'Retirer des favoris' : 'Ajouter aux favoris'">
              <svg viewBox="0 0 24 24"><path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10Z"/></svg>
            </button>
          </div>
          <div class="stay-body">
            <div class="row"><b>{{s.name}}</b><span class="rate">★ {{s.rating | number:'1.1-1'}}</span></div>
            <small>{{s.place}} · {{s.kind}}</small>
            <div class="row sfoot"><span><b>{{s.price}} TND</b> / nuit</span><button class="book" (click)="loginRequested.emit()">Réserver</button></div>
          </div>
        </article>
      </div>
      <p class="likes reveal" *ngIf="likedCount">❤ {{likedCount}} séjour{{likedCount > 1 ? 's' : ''}} en favori — <a (click)="registerRequested.emit()">créez un compte</a> pour les retrouver.</p>
    </section>

    <!-- ================= Roue des escapades ================= -->
    <section class="sec wheel-sec" id="roue">
      <div class="wheel-wrap">
        <div class="wheel-text reveal">
          <span class="eyebrow light">Jeu</span>
          <h2>La roue des <em>escapades</em></h2>
          <p>Vous hésitez ? Laissez la roue choisir votre prochaine destination et gagnez un code de réduction pour votre première réservation.</p>
          <button class="pill big" (click)="spin()" [disabled]="spinning">{{spinning ? 'La roue tourne…' : result ? 'Rejouer' : 'Tourner la roue'}}</button>
          <div class="prize" *ngIf="result && !spinning">
            <span>🎉 Destination : <b>{{result.name}}</b></span>
            <span>Code : <code>{{result.code}}</code> · -{{result.off}}%</span>
            <button class="link" (click)="registerRequested.emit()">Utiliser mon code →</button>
          </div>
        </div>
        <div class="wheel-box reveal">
          <span class="pointer"></span>
          <div class="wheel" [style.transform]="'rotate(' + angle + 'deg)'">
            <span *ngFor="let w of wheel; let i = index" class="slice-label" [style.transform]="'rotate(' + (i * 60 + 30) + 'deg) translateY(-118px)'">{{w.emoji}}<small>{{w.name}}</small></span>
          </div>
          <span class="hub">GO</span>
        </div>
      </div>
    </section>

    <!-- ================= Comment ça marche ================= -->
    <section class="sec" id="comment">
      <div class="sec-head reveal">
        <span class="eyebrow">Simple comme bonjour</span>
        <h2>Réservez en <em>3 étapes</em></h2>
      </div>
      <div class="steps">
        <div class="step reveal" *ngFor="let st of steps; let i = index" [style.transition-delay.ms]="i * 120">
          <span class="num">{{i + 1}}</span>
          <span class="st-ico">{{st.icon}}</span>
          <b>{{st.title}}</b><p>{{st.text}}</p>
        </div>
      </div>
    </section>

    <!-- ================= Avis (défilement) ================= -->
    <section class="reviews">
      <div class="marquee">
        <div class="track">
          <figure *ngFor="let r of reviewsLoop">
            <blockquote>“{{r.text}}”</blockquote>
            <figcaption><span class="av">{{r.name.charAt(0)}}</span>{{r.name}} · <small>{{r.where}}</small></figcaption>
          </figure>
        </div>
      </div>
    </section>

    <!-- ================= Appel final ================= -->
    <section class="cta">
      <img [src]="ctaImg" alt="">
      <div class="cta-inner reveal">
        <h2>Prêt à prendre le temps<br>de vous ressourcer ?</h2>
        <p>Créez votre compte gratuitement et réservez votre premier séjour dès aujourd'hui.</p>
        <div class="cta-btns">
          <button class="pill big" (click)="registerRequested.emit()">Commencer le voyage ✈</button>
          <button class="ghost light" (click)="loginRequested.emit()">J'ai déjà un compte</button>
        </div>
      </div>
    </section>

    <footer class="foot">
      <span class="logo"><span class="logo-img"></span>StayEasy</span>
      <small>Hébergement & colocation · Prenez le temps de vous ressourcer · © 2026</small>
    </footer>
  </div>
  `,
  styles: [`
  :host{display:block;--v:#4a2766;--v2:#6b3a8e;--o:#9b5fb0;--t:#2a9d9f;--t2:#5fd0cd;--n:#1b0f29;--ink:#1d1626;--tx:#5a5266;--mu:#8f8799;--ln:#ece6f1;
    font-family:'Plus Jakarta Sans','Segoe UI',system-ui,sans-serif;color:var(--ink);background:#fff}
  *{box-sizing:border-box}
  button{font:inherit;cursor:pointer}
  svg{fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
  em{font-style:normal;background:linear-gradient(90deg,var(--o),var(--t));-webkit-background-clip:text;background-clip:text;color:transparent}

  /* Nav */
  .nav{position:fixed;inset:0 0 auto;z-index:30;display:flex;align-items:center;gap:28px;padding:18px clamp(18px,5vw,64px);color:#fff;transition:background .3s,box-shadow .3s,padding .3s}
  .nav.solid{background:#ffffffeb;backdrop-filter:blur(14px);-webkit-backdrop-filter:blur(14px);color:var(--ink);box-shadow:0 6px 24px #1b0f2914;padding-top:12px;padding-bottom:12px}
  .logo{display:inline-flex;align-items:center;gap:10px;font-weight:800;font-size:19px;color:inherit;text-decoration:none}
  .logo-img{width:36px;height:36px;border-radius:10px;background:#fff url('data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path d="M3 11 12 4l9 7M5 10v10h14V10" fill="none" stroke="%234a2766" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/><path d="M12 18s-3-1.9-3-4.3a1.7 1.7 0 0 1 3-1.1 1.7 1.7 0 0 1 3 1.1c0 2.4-3 4.3-3 4.3Z" fill="%239b5fb0"/></svg>') center/70% no-repeat;box-shadow:0 4px 12px #0000002e}
  .links{display:flex;gap:26px;margin-left:auto}
  .links a{color:inherit;text-decoration:none;font-size:14.5px;font-weight:600;opacity:.88;position:relative}
  .links a::after{content:'';position:absolute;left:0;right:0;bottom:-6px;height:2px;border-radius:2px;background:var(--t2);transform:scaleX(0);transition:transform .25s}
  .links a:hover::after{transform:scaleX(1)}
  .nav-cta{display:flex;gap:10px}
  .ghost{padding:10px 18px;border-radius:999px;border:1px solid currentColor;background:transparent;color:inherit;font-weight:700;font-size:14px;transition:background .2s}
  .ghost:hover{background:#ffffff26}
  .nav.solid .ghost:hover{background:#f4eef8}
  .pill{display:inline-block;padding:11px 20px;border-radius:999px;border:0;color:#fff;font-weight:700;font-size:14px;background:linear-gradient(90deg,var(--v),var(--o));box-shadow:0 8px 22px #4a276659;transition:transform .2s,box-shadow .2s}
  .pill:hover{transform:translateY(-2px);box-shadow:0 12px 28px #4a27667a}
  .pill.big{padding:15px 28px;font-size:15.5px}
  .pill:disabled{opacity:.7;transform:none}

  /* Héros */
  .hero{position:relative;min-height:100vh;display:flex;align-items:center;padding:120px clamp(18px,5vw,64px) 90px;color:#fff;overflow:hidden;isolation:isolate}
  .hero-bg{position:absolute;inset:0;z-index:-3}
  .hero-bg img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0;transform:scale(1.12);transition:opacity 1.6s ease}
  .hero-bg img.on{opacity:1;animation:kenburns 9s ease-out forwards}
  .hero-shade{position:absolute;inset:0;z-index:-2;background:linear-gradient(100deg,#1b0f29e6 0%,#2a163db3 42%,#1b0f2933 75%,#1b0f2966 100%),linear-gradient(0deg,#1b0f2999,transparent 40%)}
  .bubble{position:absolute;z-index:-1;border-radius:50%;filter:blur(60px);opacity:.55;animation:drift 16s ease-in-out infinite alternate}
  .b1{width:380px;height:380px;background:#9b5fb0;left:-120px;top:10%}
  .b2{width:300px;height:300px;background:#2a9d9f;left:30%;bottom:-120px;animation-delay:-5s}
  .b3{width:220px;height:220px;background:#e2557f;right:10%;top:-60px;opacity:.35;animation-delay:-9s}
  .hero-inner{max-width:760px;animation:rise .9s cubic-bezier(.2,.8,.2,1) both}
  .kicker{display:inline-flex;align-items:center;gap:9px;padding:8px 14px;border-radius:999px;background:#ffffff1f;border:1px solid #ffffff33;backdrop-filter:blur(8px);font-size:13px;font-weight:600}
  .kicker i{width:8px;height:8px;border-radius:50%;background:var(--t2);box-shadow:0 0 0 0 #5fd0cd;animation:ping 2s infinite}
  h1{color:#fff;margin:22px 0 18px;font-size:clamp(40px,6vw,74px);line-height:1.04;letter-spacing:-.04em;font-weight:800}
  .rotator{position:relative;display:inline-block;height:1.1em;min-width:9ch;vertical-align:bottom;overflow:hidden}
  .rotator span{position:absolute;left:0;top:0;white-space:nowrap;background:linear-gradient(90deg,#f3c9ff,#5fd0cd);-webkit-background-clip:text;background-clip:text;color:transparent;transform:translateY(110%);opacity:0;transition:transform .6s cubic-bezier(.2,.8,.2,1),opacity .6s}
  .rotator span.on{transform:none;opacity:1}
  .hero-inner>p{max-width:560px;font-size:18px;line-height:1.6;color:#ffffffd9;margin:0 0 30px}

  .search{display:grid;grid-template-columns:1.3fr 1fr 1fr auto;gap:6px;padding:8px;border-radius:22px;background:#fff;color:var(--ink);box-shadow:0 24px 60px #0d06188c;max-width:760px}
  .search label{display:flex;flex-direction:column;gap:3px;padding:10px 16px;border-radius:16px;transition:background .2s}
  .search label:hover{background:#f7f3fa}
  .search label+label{border-left:1px solid var(--ln)}
  .search label>span{font-size:11px;font-weight:700;letter-spacing:.1em;text-transform:uppercase;color:var(--o)}
  .search select,.search input{border:0;background:transparent;font:600 15px inherit;font-family:inherit;color:var(--ink);padding:0;outline:0;width:100%}
  .stepper{display:flex;align-items:center;gap:12px}
  .stepper b{min-width:16px;text-align:center;font-size:15px}
  .stepper button{width:26px;height:26px;border-radius:50%;border:1px solid var(--ln);background:#fff;color:var(--v);font-weight:800;line-height:1}
  .stepper button:hover{border-color:var(--o)}
  .go{display:flex;align-items:center;gap:8px;padding:0 26px;border:0;border-radius:16px;color:#fff;font-weight:700;font-size:15px;background:linear-gradient(135deg,var(--v),var(--o));transition:filter .2s}
  .go:hover{filter:brightness(1.12)}
  .go svg{width:18px;height:18px}

  .stats{display:flex;gap:42px;margin-top:34px}
  .stats b{display:block;font-size:30px;font-weight:800;letter-spacing:-.02em}
  .stats b em{font-size:22px;margin-left:2px}
  .stats small{font-size:13px;color:#ffffffb3}

  .float{position:absolute;display:flex;align-items:center;gap:12px;padding:12px 16px;border-radius:16px;background:#ffffffeb;color:var(--ink);box-shadow:0 18px 40px #0d061866;backdrop-filter:blur(8px);animation:float 6s ease-in-out infinite}
  .float b{display:block;font-size:13.5px}.float small{font-size:12px;color:var(--mu)}
  .f1{right:7%;top:30%}
  .f2{right:15%;bottom:16%;animation-delay:-3s}
  .fi{width:34px;height:34px;border-radius:10px;display:grid;place-items:center;font-weight:800}
  .fi.ok{background:#e3f4f4;color:var(--t)}
  .avs{display:flex}.avs i{width:30px;height:30px;border-radius:50%;display:grid;place-items:center;font-style:normal;font-size:12px;font-weight:800;border:2px solid #fff;margin-left:-8px}
  .avs i:first-child{margin-left:0;background:#f3c9ff;color:var(--v)}.avs i:nth-child(2){background:#5fd0cd;color:#0f4d4e}.avs i:nth-child(3){background:#ffd28a;color:#6b3d00}
  .scroll-hint{position:absolute;left:50%;bottom:26px;width:26px;height:42px;margin-left:-13px;border:2px solid #ffffffb3;border-radius:14px}
  .scroll-hint span{position:absolute;left:50%;top:8px;width:4px;height:8px;margin-left:-2px;border-radius:2px;background:#fff;animation:wheelDot 1.6s infinite}

  /* Sections */
  .sec{padding:100px clamp(18px,5vw,64px)}
  .sec.alt{background:linear-gradient(180deg,#faf7fc,#fff)}
  .sec-head{max-width:640px;margin:0 auto 46px;text-align:center}
  .eyebrow{display:inline-block;margin-bottom:12px;font-size:12px;font-weight:800;letter-spacing:.16em;text-transform:uppercase;color:var(--o)}
  .eyebrow.light{color:var(--t2)}
  h2{color:inherit;margin:0;font-size:clamp(30px,4vw,46px);line-height:1.1;letter-spacing:-.035em;font-weight:800}
  .sec-head p{margin:14px 0 0;color:var(--tx);font-size:16.5px;line-height:1.6}

  .reveal{opacity:0;transform:translateY(28px);transition:opacity .8s cubic-bezier(.2,.8,.2,1),transform .8s cubic-bezier(.2,.8,.2,1)}
  .reveal.in{opacity:1;transform:none}

  /* Destinations */
  .dest-grid{display:grid;grid-template-columns:repeat(4,1fr);grid-auto-rows:230px;gap:18px;max-width:1240px;margin:0 auto}
  .dest{position:relative;overflow:hidden;border:0;padding:0;border-radius:24px;text-align:left;color:#fff;background:#ddd;box-shadow:0 10px 30px #1b0f291f}
  .dest.big{grid-column:span 2;grid-row:span 2}
  .dest img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;transition:transform 1.2s cubic-bezier(.2,.8,.2,1)}
  .dest::after{content:'';position:absolute;inset:0;background:linear-gradient(0deg,#1b0f29d9 0%,#1b0f2900 55%)}
  .dest:hover img{transform:scale(1.1)}
  .dest-info{position:absolute;left:22px;bottom:20px;right:22px;z-index:1;transition:transform .4s}
  .dest:hover .dest-info{transform:translateY(-6px)}
  .dest-info b{display:block;font-size:22px;font-weight:800;letter-spacing:-.02em}
  .dest.big .dest-info b{font-size:32px}
  .dest-info small{font-size:13.5px;color:#ffffffcc}
  .dest-count{position:absolute;top:16px;right:16px;z-index:1;padding:6px 12px;border-radius:999px;background:#ffffffe6;color:var(--v);font-size:12px;font-weight:800}

  /* Séjours */
  .filters{display:flex;justify-content:center;flex-wrap:wrap;gap:10px;margin:-18px 0 34px}
  .filters button{padding:9px 18px;border-radius:999px;border:1px solid var(--ln);background:#fff;font-weight:700;font-size:14px;color:var(--tx);transition:all .2s}
  .filters button:hover{border-color:var(--o);color:var(--v)}
  .filters button.on{background:var(--v);border-color:var(--v);color:#fff;box-shadow:0 8px 18px #4a276640}
  .stays{display:grid;grid-template-columns:repeat(auto-fill,minmax(270px,1fr));gap:22px;max-width:1240px;margin:0 auto}
  .stay{border-radius:22px;background:#fff;overflow:hidden;box-shadow:0 10px 30px #1b0f2914;transition:transform .3s,box-shadow .3s;animation:pop .6s cubic-bezier(.2,.8,.2,1) both}
  .stay:hover{transform:translateY(-8px) rotate(-.4deg);box-shadow:0 22px 48px #1b0f2926}
  .stay-img{position:relative;height:200px;overflow:hidden}
  .stay-img img{width:100%;height:100%;object-fit:cover;transition:transform 1s}
  .stay:hover .stay-img img{transform:scale(1.08)}
  .tag{position:absolute;left:14px;top:14px;padding:6px 11px;border-radius:999px;background:#fff;color:var(--v);font-size:12px;font-weight:800}
  .heart{position:absolute;right:12px;top:12px;width:38px;height:38px;border-radius:50%;border:0;display:grid;place-items:center;background:#ffffffe6;color:var(--v);transition:transform .2s}
  .heart svg{width:18px;height:18px}
  .heart:hover{transform:scale(1.12)}
  .heart.on{color:#e2557f;animation:heartbeat .5s}
  .heart.on svg{fill:#e2557f}
  .stay-body{padding:16px 18px 18px}
  .row{display:flex;justify-content:space-between;align-items:center;gap:10px}
  .row>b{font-size:17px;font-weight:800;letter-spacing:-.01em}
  .rate{font-size:13.5px;font-weight:700;color:#e0a32e}
  .stay-body small{display:block;margin:4px 0 14px;font-size:13px;color:var(--mu)}
  .sfoot{padding-top:14px;border-top:1px solid var(--ln)}
  .sfoot span{font-size:13.5px;color:var(--mu)}
  .sfoot span b{font-size:17px;color:var(--v)}
  .book{padding:9px 16px;border-radius:12px;border:0;background:#f3edf8;color:var(--v);font-weight:800;font-size:13.5px;transition:all .2s}
  .book:hover{background:var(--v);color:#fff}
  .likes{text-align:center;margin:30px 0 0;color:var(--tx);font-weight:600}
  .likes a{color:var(--t);cursor:pointer;text-decoration:underline}

  /* Roue */
  .wheel-sec{background:radial-gradient(70% 90% at 80% 50%,#3d1f57 0%,var(--n) 70%);color:#fff;overflow:hidden}
  .wheel-wrap{display:grid;grid-template-columns:1fr 1fr;gap:60px;align-items:center;max-width:1100px;margin:0 auto}
  .wheel-text p{color:#ffffffbf;font-size:16.5px;line-height:1.65;margin:16px 0 28px;max-width:440px}
  .prize{display:flex;flex-direction:column;gap:8px;margin-top:24px;padding:18px 20px;border-radius:18px;background:#ffffff14;border:1px solid #ffffff2e;max-width:420px;animation:pop .5s both}
  .prize b{color:var(--t2)}
  .prize code{padding:3px 9px;border-radius:8px;background:#fff;color:var(--v);font-weight:800;letter-spacing:.06em}
  .link{align-self:flex-start;border:0;background:none;color:#f3c9ff;font-weight:700;padding:0}
  .wheel-box{position:relative;width:340px;height:340px;margin:0 auto}
  .wheel{position:absolute;inset:0;border-radius:50%;border:8px solid #fff;box-shadow:0 0 0 6px #ffffff26,0 30px 70px #00000080;
    background:conic-gradient(#9b5fb0 0 60deg,#2a9d9f 60deg 120deg,#e2557f 120deg 180deg,#6b3a8e 180deg 240deg,#d9851a 240deg 300deg,#3f6fd1 300deg 360deg);
    transition:transform 4.2s cubic-bezier(.12,.75,.15,1)}
  .slice-label{position:absolute;left:50%;top:50%;width:90px;margin:-22px 0 0 -45px;text-align:center;font-size:26px;line-height:1}
  .slice-label small{display:block;margin-top:4px;font-size:11px;font-weight:800;letter-spacing:.02em}
  .pointer{position:absolute;left:50%;top:-18px;z-index:2;margin-left:-16px;border:16px solid transparent;border-top:28px solid #fff;filter:drop-shadow(0 4px 6px #0006)}
  .hub{position:absolute;left:50%;top:50%;width:70px;height:70px;margin:-35px 0 0 -35px;border-radius:50%;display:grid;place-items:center;background:#fff;color:var(--v);font-weight:800;box-shadow:0 6px 18px #0006}

  /* Étapes */
  .steps{display:grid;grid-template-columns:repeat(3,1fr);gap:22px;max-width:1100px;margin:0 auto}
  .step{position:relative;padding:34px 28px 30px;border-radius:24px;background:#fff;border:1px solid var(--ln);box-shadow:0 10px 30px #1b0f290f}
  .step:hover .st-ico{transform:rotate(-8deg) scale(1.1)}
  .num{position:absolute;right:22px;top:16px;font-size:54px;font-weight:800;color:#f1eaf6;line-height:1}
  .st-ico{display:grid;place-items:center;width:58px;height:58px;border-radius:18px;font-size:28px;background:linear-gradient(135deg,#f3eaf8,#e3f4f4);transition:transform .3s}
  .step b{display:block;margin:20px 0 8px;font-size:19px;font-weight:800}
  .step p{margin:0;color:var(--tx);line-height:1.6;font-size:15px}

  /* Avis */
  .reviews{padding:10px 0 90px;overflow:hidden}
  .marquee{mask:linear-gradient(90deg,transparent,#000 10%,#000 90%,transparent);-webkit-mask:linear-gradient(90deg,transparent,#000 10%,#000 90%,transparent)}
  .track{display:flex;gap:20px;width:max-content;animation:marquee 40s linear infinite}
  .marquee:hover .track{animation-play-state:paused}
  .track figure{margin:0;width:340px;padding:22px 24px;border-radius:20px;background:#faf7fc;border:1px solid var(--ln)}
  .track blockquote{margin:0 0 14px;font-size:15px;line-height:1.6;color:var(--ink)}
  .track figcaption{display:flex;align-items:center;gap:9px;font-weight:700;font-size:14px}
  .track figcaption small{color:var(--mu);font-weight:600}
  .av{width:32px;height:32px;border-radius:50%;display:grid;place-items:center;background:linear-gradient(135deg,var(--o),var(--t));color:#fff;font-size:13px}

  /* CTA */
  .cta{position:relative;margin:0 clamp(18px,5vw,64px) 60px;border-radius:32px;overflow:hidden;min-height:420px;display:grid;place-items:center;text-align:center;color:#fff;isolation:isolate}
  .cta img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;z-index:-2;animation:kenburns 20s ease-in-out infinite alternate}
  .cta::before{content:'';position:absolute;inset:0;z-index:-1;background:linear-gradient(135deg,#4a2766e6,#2a9d9fb3)}
  .cta-inner{padding:60px 24px}
  .cta p{color:#ffffffd9;font-size:17px;margin:16px 0 30px}
  .cta-btns{display:flex;justify-content:center;flex-wrap:wrap;gap:12px}
  .ghost.light{color:#fff;padding:15px 24px}
  .foot{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px;padding:26px clamp(18px,5vw,64px);border-top:1px solid var(--ln);color:var(--tx)}
  .foot small{color:var(--mu)}

  /* Animations */
  @keyframes kenburns{from{transform:scale(1.12)}to{transform:scale(1)}}
  @keyframes drift{to{transform:translate(70px,40px) scale(1.15)}}
  @keyframes rise{from{opacity:0;transform:translateY(24px)}to{opacity:1;transform:none}}
  @keyframes float{0%,100%{transform:translateY(0)}50%{transform:translateY(-14px)}}
  @keyframes ping{0%{box-shadow:0 0 0 0 #5fd0cdb3}100%{box-shadow:0 0 0 10px #5fd0cd00}}
  @keyframes wheelDot{0%{opacity:0;transform:translateY(0)}40%{opacity:1}100%{opacity:0;transform:translateY(14px)}}
  @keyframes pop{from{opacity:0;transform:scale(.94) translateY(16px)}to{opacity:1;transform:none}}
  @keyframes heartbeat{0%{transform:scale(1)}30%{transform:scale(1.35)}60%{transform:scale(.9)}100%{transform:scale(1)}}
  @keyframes marquee{to{transform:translateX(-50%)}}
  @media (prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}.reveal{opacity:1;transform:none}}

  /* Responsive */
  @media (max-width:1100px){.links{display:none}.f1,.f2{display:none}}
  @media (max-width:900px){
    .dest-grid{grid-template-columns:repeat(2,1fr);grid-auto-rows:190px}
    .wheel-wrap{grid-template-columns:1fr;text-align:center}.wheel-text p,.prize{margin-left:auto;margin-right:auto}.prize{align-items:center}.link{align-self:center}
    .steps{grid-template-columns:1fr}
    .search{grid-template-columns:1fr 1fr}.search label+label{border-left:0}.go{grid-column:span 2;padding:14px}
  }
  @media (max-width:560px){
    .nav-cta .pill{display:none}
    .hero{padding-top:100px}
    .stats{gap:24px}.stats b{font-size:24px}
    .search{grid-template-columns:1fr}.go{grid-column:auto}
    .dest-grid{grid-template-columns:1fr}.dest.big{grid-column:auto;grid-row:span 1}
    .wheel-box{width:280px;height:280px}.slice-label{font-size:21px}
  }
  `],
})
export class LandingComponent implements AfterViewInit, OnDestroy {
  @Output() loginRequested = new EventEmitter<void>();
  @Output() registerRequested = new EventEmitter<void>();

  constructor(private host: ElementRef<HTMLElement>, private promotions: PromotionService) {}

  heroImgs = [img('1507525428034-b723cf961d3e', 1800), img('1566073771259-6a8506099945', 1800), img('1523217582562-09d0def993a6', 1800)];
  ctaImg = img('1520250497591-112f2f40a3f4', 1600);
  heroIndex = 0;
  words = ['au bord de la mer', 'en colocation', 'dans le désert', 'tout en douceur'];
  wordIndex = 0;
  scrolled = false;
  counter = { stays: 0, travellers: 0 };

  destinations: Destination[] = [
    { name: 'Tabarka', hint: 'Mer turquoise et forêts de chênes-lièges', count: 24, img: img('1566073771259-6a8506099945') },
    { name: 'Sidi Bou Saïd', hint: 'Maisons blanches et portes bleues', count: 18, img: img('1523217582562-09d0def993a6', 800) },
    { name: 'Tozeur', hint: 'Oasis et dunes du Sud', count: 11, img: img('1509316785289-025f5b846b35', 800) },
    { name: 'Hammamet', hint: 'Plages dorées et couchers de soleil', count: 31, img: img('1507525428034-b723cf961d3e', 800) },
    { name: 'Aïn Draham', hint: 'Montagnes vertes et grand calme', count: 9, img: img('1520250497591-112f2f40a3f4', 800) },
  ];
  where = this.destinations[0].name;
  from = new Date(Date.now() + 7 * 864e5).toISOString().slice(0, 10);
  guests = 2;

  filters = ['Tous', 'Maison d\'hôtes', 'Colocation', 'Villa'];
  filter = 'Tous';
  stays: Stay[] = [
    { name: 'Dar El Bahr', place: 'Tabarka', kind: 'Maison d\'hôtes', price: 180, rating: 4.9, img: img('1566073771259-6a8506099945', 700), tag: 'Coup de cœur' },
    { name: 'Nature Escape', place: 'Aïn Draham', kind: 'Colocation', price: 65, rating: 4.8, img: img('1520250497591-112f2f40a3f4', 700), tag: 'Places dispo' },
    { name: 'Dar Yasmine', place: 'Sidi Bou Saïd', kind: 'Maison d\'hôtes', price: 210, rating: 5.0, img: img('1523217582562-09d0def993a6', 700) },
    { name: 'Villa Lumière', place: 'Hammamet', kind: 'Villa', price: 320, rating: 4.7, img: img('1600585154340-be6161a56a0c', 700), tag: 'Nouveau' },
    { name: 'Chambre Jasmin', place: 'Tunis', kind: 'Maison d\'hôtes', price: 95, rating: 4.6, img: img('1505693416388-ac5ce068fe85', 700) },
    { name: 'Oasis Coloc', place: 'Tozeur', kind: 'Colocation', price: 55, rating: 4.8, img: img('1509316785289-025f5b846b35', 700), tag: 'Aventure' },
  ];
  get filteredStays(): Stay[] { return this.filter === 'Tous' ? this.stays : this.stays.filter(s => s.kind === this.filter); }
  get likedCount(): number { return this.stays.filter(s => s.liked).length; }
  like(s: Stay, e: Event): void { e.stopPropagation(); s.liked = !s.liked; }

  wheel = [
    { emoji: '🏖️', name: 'Hammamet' }, { emoji: '🌿', name: 'Aïn Draham' }, { emoji: '🏜️', name: 'Tozeur' },
    { emoji: '🌊', name: 'Tabarka' }, { emoji: '🕌', name: 'Sidi Bou' }, { emoji: '🏝️', name: 'Djerba' },
  ];
  angle = 0; spinning = false;
  result: { name: string; code: string; off: number } | null = null;
  spin(): void {
    if (this.spinning) return;
    this.spinning = true; this.result = null;
    const index = Math.floor(Math.random() * this.wheel.length);
    // La part i occupe [i*60, i*60+60] ; on amène son centre sous le pointeur (en haut).
    const target = 360 - (index * 60 + 30);
    const current = ((this.angle % 360) + 360) % 360;
    this.angle += 360 * 5 + ((target - current + 360) % 360);
    setTimeout(() => {
      const off = [10, 15, 20][Math.floor(Math.random() * 3)];
      const w = this.wheel[index];
      this.result = { name: w.name === 'Sidi Bou' ? 'Sidi Bou Saïd' : w.name, code: 'ESCAPE' + off, off };
      this.promotions.save({ destination: this.result.name, code: this.result.code, discountPercent: off });
      this.spinning = false;
    }, 4300);
  }

  steps = [
    { icon: '🔎', title: 'Trouvez votre lieu', text: 'Parcourez les maisons d\'hôtes et colocations, filtrez par destination et par ambiance.' },
    { icon: '📅', title: 'Réservez en un clic', text: 'Choisissez vos dates, payez en toute sécurité et recevez votre confirmation instantanément.' },
    { icon: '🧳', title: 'Profitez du séjour', text: 'Suivez votre réservation, vos factures et vos notifications depuis votre espace personnel.' },
  ];

  reviews = [
    { name: 'Leïla', where: 'Dar El Bahr, Tabarka', text: 'Un accueil incroyable et une vue sur la mer à couper le souffle. On reviendra !' },
    { name: 'Sami', where: 'Nature Escape', text: 'La colocation m\'a permis de rencontrer des voyageurs géniaux. Super ambiance.' },
    { name: 'Meriem', where: 'Dar Yasmine', text: 'Réservation ultra simple, et la notification de confirmation est arrivée tout de suite.' },
    { name: 'Youssef', where: 'Oasis Coloc, Tozeur', text: 'Le désert au lever du soleil… une expérience magique, et à petit prix.' },
    { name: 'Inès', where: 'Villa Lumière', text: 'Tout était parfait, propre et calme. Exactement ce qu\'il me fallait pour me ressourcer.' },
  ];
  reviewsLoop = [...this.reviews, ...this.reviews];

  private timers: number[] = [];
  private observer?: IntersectionObserver;
  private onScroll = () => { this.scrolled = window.scrollY > 40; };

  ngAfterViewInit(): void {
    window.addEventListener('scroll', this.onScroll, { passive: true });
    this.timers.push(window.setInterval(() => this.heroIndex = (this.heroIndex + 1) % this.heroImgs.length, 7000));
    this.timers.push(window.setInterval(() => this.wordIndex = (this.wordIndex + 1) % this.words.length, 2600));
    this.countUp();
    this.observer = new IntersectionObserver(entries => entries.forEach(e => {
      if (e.isIntersecting) { e.target.classList.add('in'); this.observer?.unobserve(e.target); }
    }), { threshold: 0.15 });
    this.host.nativeElement.querySelectorAll('.reveal').forEach(el => this.observer!.observe(el));
  }

  private countUp(): void {
    const goal = { stays: 120, travellers: 3500 }; const start = performance.now(); const dur = 1800;
    const step = (t: number) => {
      const p = Math.min(1, (t - start) / dur); const e = 1 - Math.pow(1 - p, 3);
      this.counter = { stays: Math.round(goal.stays * e), travellers: Math.round(goal.travellers * e) };
      if (p < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }

  ngOnDestroy(): void {
    window.removeEventListener('scroll', this.onScroll);
    this.timers.forEach(t => clearInterval(t));
    this.observer?.disconnect();
  }
}
