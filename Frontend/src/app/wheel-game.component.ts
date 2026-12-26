import { CommonModule } from '@angular/common';
import { Component, OnDestroy } from '@angular/core';
import { PromoReward, PromotionService } from './promotion.service';

interface WheelDestination {
  emoji: string;
  name: string;
  label: string;
}

@Component({
  selector: 'app-wheel-game',
  standalone: true,
  imports: [CommonModule],
  template: `
    <section class="wheel-page">
      <header class="wheel-heading">
        <div>
          <p class="eyebrow">Jeu StayEasy</p>
          <h1>La roue des escapades</h1>
          <p class="intro">Lancez la roue, choisissez votre prochaine destination et gagnez un code promo.</p>
        </div>
      </header>

      <div class="wheel-layout">
        <div class="wheel-copy">
          <span class="game-pill">✨ Une surprise pour votre prochain séjour</span>
          <h2>Prêt à découvrir<br><em>la Tunisie autrement ?</em></h2>
          <p>Chaque tour révèle une destination et une remise à utiliser dans le formulaire de paiement.</p>
          <button type="button" class="spin-button" (click)="spin()" [disabled]="spinning">
            {{ spinning ? 'La roue tourne…' : 'Lancer la roue' }}
          </button>
          <div class="reward-card" *ngIf="reward && !spinning" role="status" aria-live="polite">
            <div class="celebration" aria-hidden="true">
              <span *ngFor="let bit of confetti; let i = index" [style.left.%]="i * 6 + 2"
                [style.animation-delay.ms]="i * 85">✦</span>
            </div>
            <p class="congrats">🎉 Félicitations !</p>
            <p>Destination : <strong>{{ reward.destination }}</strong></p>
            <p>Votre remise : <strong>{{ reward.discountPercent }} %</strong></p>
            <div class="promo-code"><span>Code à saisir au paiement</span><code>{{ reward.code }}</code></div>
            <small>Le code est gardé pour cette session et sera proposé sur votre prochaine facture.</small>
          </div>
        </div>

        <div class="wheel-stage" [class.is-spinning]="spinning">
          <span class="pointer" aria-hidden="true"></span>
          <div class="wheel" [style.transform]="'rotate(' + angle + 'deg)'"
            [attr.aria-label]="spinning ? 'La roue tourne' : 'Roue des destinations'">
            <span *ngFor="let item of destinations; let i = index" class="slice-label"
              [style.transform]="'rotate(' + (i * 60 + 30) + 'deg) translateY(-118px)'">
              {{ item.emoji }}<small>{{ item.label }}</small>
            </span>
          </div>
          <span class="hub">GO</span>
        </div>
      </div>
    </section>
  `,
  styles: [`
    :host { display:block; color:#21152b; font-family:'Plus Jakarta Sans','Segoe UI',system-ui,sans-serif; }
    .wheel-page { position:relative; overflow:hidden; min-height:650px; padding:clamp(22px,4vw,48px); border-radius:28px; background:radial-gradient(ellipse at 86% 16%,#eee0f4 0,transparent 34%),linear-gradient(135deg,#fbf8fc,#eef8f6); }
    .wheel-heading { margin:0 auto 28px; max-width:1100px; }
    .eyebrow { margin:0 0 7px; color:#9b5fb0; font-size:12px; font-weight:800; letter-spacing:.15em; text-transform:uppercase; }
    .wheel-heading h1 { margin:0; color:#4a2766; font-size:clamp(30px,4vw,46px); font-weight:850; letter-spacing:-.04em; }
    .intro { max-width:650px; margin:9px 0 0; color:#756881; line-height:1.55; }
    .wheel-layout { display:grid; grid-template-columns:minmax(0,1fr) minmax(320px,.9fr); gap:clamp(28px,6vw,82px); align-items:center; max-width:1100px; margin:0 auto; padding:clamp(24px,4vw,46px); border-radius:30px; background:linear-gradient(120deg,#311940,#4a2766 55%,#236f74); box-shadow:0 24px 55px #4a276626; color:#fff; }
    .wheel-copy h2 { margin:18px 0 10px; font-size:clamp(28px,3.8vw,42px); line-height:1.1; letter-spacing:-.04em; }
    .wheel-copy h2 em { color:#8ee0d6; font-style:normal; }
    .wheel-copy>p { max-width:470px; color:#ffffffc9; font-size:15px; line-height:1.65; }
    .game-pill { display:inline-flex; padding:8px 13px; border:1px solid #ffffff36; border-radius:99px; background:#ffffff12; color:#e7d3f0; font-size:12px; font-weight:750; }
    .spin-button { min-height:50px; margin-top:10px; padding:12px 23px; border:0; border-radius:99px; background:linear-gradient(90deg,#2a9d9f,#5fd0cd); color:#102e36; cursor:pointer; font:inherit; font-weight:850; box-shadow:0 10px 24px #0e101f40; transition:transform .2s,box-shadow .2s; }
    .spin-button:hover:not(:disabled) { transform:translateY(-2px); box-shadow:0 15px 28px #0e101f60; }
    .spin-button:disabled { cursor:wait; opacity:.72; }
    .reward-card { position:relative; overflow:hidden; max-width:440px; margin-top:22px; padding:19px 21px; border:1px solid #ffffff3b; border-radius:20px; background:#ffffff18; animation:reward-pop .45s ease both; }
    .reward-card p { margin:7px 0; }
    .reward-card .congrats { color:#a0f1d8; font-size:20px; font-weight:850; }
    .promo-code { display:flex; align-items:center; justify-content:space-between; gap:12px; margin:14px 0 10px; padding:11px 13px; border-radius:13px; background:#fff; color:#4a2766; }
    .promo-code span { font-size:12px; font-weight:700; }
    .promo-code code { color:#9b5fb0; font-size:17px; font-weight:900; letter-spacing:.08em; }
    .reward-card small { color:#ffffffbf; font-size:11px; }
    .celebration { position:absolute; inset:0; overflow:hidden; pointer-events:none; }
    .celebration span { position:absolute; top:-18px; color:#ffe58a; font-size:15px; animation:confetti-fall 2.2s ease-in infinite; }
    .wheel-stage { position:relative; width:min(340px,78vw); aspect-ratio:1; margin:10px auto; }
    .wheel { position:absolute; inset:0; border:9px solid #fff; border-radius:50%; background:conic-gradient(#9b5fb0 0 60deg,#2a9d9f 60deg 120deg,#e2557f 120deg 180deg,#6b3a8e 180deg 240deg,#d9851a 240deg 300deg,#3f6fd1 300deg 360deg); box-shadow:0 0 0 7px #ffffff30,0 28px 60px #00000055; transition:transform 4.3s cubic-bezier(.12,.75,.15,1); }
    .wheel-stage.is-spinning .wheel { filter:saturate(1.1); }
    .slice-label { position:absolute; top:50%; left:50%; width:90px; margin:-22px 0 0 -45px; text-align:center; font-size:26px; line-height:1; }
    .slice-label small { display:block; margin-top:4px; font-size:10px; font-weight:850; }
    .pointer { position:absolute; z-index:2; top:-17px; left:50%; margin-left:-15px; border:15px solid transparent; border-top:27px solid #fff; filter:drop-shadow(0 4px 5px #0007); }
    .hub { position:absolute; top:50%; left:50%; display:grid; width:70px; height:70px; place-items:center; margin:-35px 0 0 -35px; border:5px solid #efe5f3; border-radius:50%; background:#fff; color:#4a2766; font-size:18px; font-weight:900; box-shadow:0 6px 18px #0005; }
    @keyframes confetti-fall { 0% { opacity:0; transform:translateY(0) rotate(0); } 15% { opacity:1; } 100% { opacity:0; transform:translateY(190px) rotate(220deg); } }
    @keyframes reward-pop { from { opacity:0; transform:translateY(12px) scale(.97); } to { opacity:1; transform:none; } }
    @media(max-width:800px) { .wheel-layout { grid-template-columns:1fr; text-align:center; } .wheel-copy>p,.reward-card { margin-left:auto; margin-right:auto; } .wheel-stage { grid-row:1; } }
    @media(max-width:520px) { .wheel-page { min-height:0; padding:14px; border-radius:20px; } .wheel-layout { padding:24px 16px; border-radius:22px; } .promo-code { align-items:flex-start; flex-direction:column; } }
    @media(prefers-reduced-motion:reduce) { *,*::before,*::after { animation:none!important; transition:none!important; } }
  `]
})
export class WheelGameComponent implements OnDestroy {
  readonly destinations: WheelDestination[] = [
    { emoji: '🏖️', name: 'Hammamet', label: 'Hammamet' },
    { emoji: '🌿', name: 'Aïn Draham', label: 'Aïn Draham' },
    { emoji: '🏜️', name: 'Tozeur', label: 'Tozeur' },
    { emoji: '🌊', name: 'Tabarka', label: 'Tabarka' },
    { emoji: '🕌', name: 'Sidi Bou Saïd', label: 'Sidi Bou' },
    { emoji: '🏝️', name: 'Djerba', label: 'Djerba' },
  ];
  readonly confetti = Array.from({ length: 16 }, (_, index) => index);
  angle = 0;
  spinning = false;
  reward: PromoReward | null = this.promotions.currentReward;
  private spinTimer?: number;

  constructor(private promotions: PromotionService) {}

  spin(): void {
    if (this.spinning) return;
    this.spinning = true;
    this.reward = null;
    const index = Math.floor(Math.random() * this.destinations.length);
    const discountPercent = [10, 15, 20][Math.floor(Math.random() * 3)];
    const target = 360 - (index * 60 + 30);
    const current = ((this.angle % 360) + 360) % 360;
    this.angle += 360 * 5 + ((target - current + 360) % 360);

    this.spinTimer = window.setTimeout(() => {
      const destination = this.destinations[index].name;
      this.reward = { destination, discountPercent, code: `ESCAPE${discountPercent}` };
      this.promotions.save(this.reward);
      this.spinning = false;
      this.spinTimer = undefined;
    }, 4300);
  }

  ngOnDestroy(): void {
    if (this.spinTimer !== undefined) window.clearTimeout(this.spinTimer);
  }
}
