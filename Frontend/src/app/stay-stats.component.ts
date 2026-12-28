import { Component, Input } from '@angular/core';
import { CountUpDirective } from './dashboard.component';

export interface StatBar { label: string; full: string; value: number; }
export interface StayStats {
  figures: { label: string; value: number; unit?: string; hint: string }[];
  parts: { label: string; value: number; color: string }[];
  months: StatBar[];
  ranking: { label: string; value: number }[];
}

export function nightsBetween(start: string, end: string): number {
  const nights = Math.round((Date.parse(end) - Date.parse(start)) / 86_400_000);
  return nights > 0 ? nights : 0;
}
export function average(values: number[]): number {
  return values.length ? Math.round(values.reduce((a, b) => a + b, 0) / values.length * 10) / 10 : 0;
}
/** Nombre d'éléments par nom, du plus fréquent au moins fréquent. */
export function rank(names: string[], weight: (index: number) => number = () => 1): StayStats['ranking'] {
  const totals = new Map<string, number>();
  names.forEach((name, i) => totals.set(name, (totals.get(name) ?? 0) + weight(i)));
  return [...totals].map(([label, value]) => ({ label, value })).sort((a, b) => b.value - a.value).slice(0, 5);
}
/** Compte des dates par mois : au moins 6 mois, au plus les 12 derniers. */
export function byMonth(dates: string[]): StatBar[] {
  const index = (d: string) => Number(d.slice(0, 4)) * 12 + Number(d.slice(5, 7)) - 1;
  const all = dates.filter(Boolean).map(index);
  if (!all.length) return [];
  const last = Math.max(...all), first = Math.max(Math.min(...all), last - 11);
  return Array.from({ length: Math.max(6, last - first + 1) }, (_, i) => {
    const month = first + i, day = new Date(Math.floor(month / 12), month % 12, 1);
    return { label: day.toLocaleDateString('fr-FR', { month: 'short' }), full: day.toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' }),
      value: all.filter(x => x === month).length };
  });
}

/** Bloc de statistiques partagé par les pages Réservations et Colocation. */
@Component({
  selector: 'app-stay-stats', standalone: true, imports: [CountUpDirective],
  template: `
  <section class="stay-stats" aria-label="Statistiques">
    <header><h2>{{heading}}</h2><p>{{caption}}</p></header>
    <dl class="figures">
      @for (f of data.figures; track f.label) {
        <div><dt>{{f.label}}</dt><dd><span [appCountUp]="f.value"></span>@if (f.unit) {<small>{{f.unit}}</small>}</dd><p>{{f.hint}}</p></div>
      }
    </dl>
    @if (total) {
      <div class="plots">
        <figure>
          <figcaption>{{monthsTitle}}</figcaption>
          <div class="columns">
            @for (m of data.months; track m.full; let i = $index) {
              <div class="column" tabindex="0" role="img" [attr.aria-label]="m.full + ' : ' + m.value">
                <span class="track"><b>{{m.value || ''}}</b><i [style.height.%]="m.value / top(data.months) * 84" [style.animation-delay.ms]="i * 60"></i></span>
                <span class="tick">{{m.label}}</span>
                <span class="tip" aria-hidden="true"><strong>{{m.value}}</strong>{{m.full}}</span>
              </div>
            }
          </div>
        </figure>
        <figure>
          <figcaption>{{partsTitle}}</figcaption>
          <div class="stack" aria-hidden="true">
            @for (p of data.parts; track p.label) { @if (p.value) { <i [style.flex-grow]="p.value" [style.background]="p.color" [title]="p.label + ' : ' + p.value"></i> } }
          </div>
          <ul class="legend">
            @for (p of data.parts; track p.label) { <li><i [style.background]="p.color"></i>{{p.label}}<b>{{p.value}}</b><small>{{percent(p.value)}} %</small></li> }
          </ul>
        </figure>
        <figure>
          <figcaption>{{rankTitle}}</figcaption>
          <ol class="ranking">
            @for (r of data.ranking; track r.label; let i = $index) {
              <li><span>{{r.label}}</span><b>{{r.value}}</b><em><i [style.width.%]="r.value / top(data.ranking) * 100" [style.animation-delay.ms]="i * 90"></i></em></li>
            }
          </ol>
        </figure>
      </div>
      <details><summary>Voir les chiffres en tableau</summary>
        <table><thead><tr><th scope="col">{{monthsTitle}}</th><th scope="col">Nombre</th></tr></thead>
          <tbody>@for (m of data.months; track m.full) { <tr><td>{{m.full}}</td><td>{{m.value}}</td></tr> }</tbody></table>
      </details>
    } @else { <p class="none">{{emptyText}}</p> }
  </section>`,
  styles: [`
    :host{display:block;color:var(--ink)}
    .stay-stats{display:block;margin:0 0 26px;padding:clamp(20px,2.6vw,32px);border:1px solid var(--line);border-radius:28px;background:radial-gradient(60% 90% at 100% 0,#e3f4f480,transparent 70%),#fff;box-shadow:0 12px 30px #4a276610}
    h2{margin:0;font-size:22px;letter-spacing:-.4px} header p{margin:5px 0 0;color:var(--text-soft);font-size:14px}
    .figures{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));margin:24px 0 0}
    .figures>div{padding:2px 20px;border-left:1px solid var(--line)} .figures>div:first-child{padding-left:0;border:0}
    dt{color:var(--text);font-size:14px;font-weight:600} dd{display:flex;flex-wrap:wrap;align-items:baseline;gap:6px;margin:6px 0 4px;color:var(--violet);font-size:clamp(28px,3vw,40px);font-weight:800;letter-spacing:-1.2px;line-height:1.05}
    dd small{font-size:15px;font-weight:700;letter-spacing:0;color:var(--text-soft)} .figures p{margin:0;color:var(--text-soft);font-size:13px;line-height:1.45}
    .plots{display:grid;grid-template-columns:1.35fr 1fr 1fr;gap:34px;margin-top:30px;padding-top:26px;border-top:1px solid var(--line)}
    figure{min-width:0;margin:0} figcaption{margin-bottom:16px;font-size:15px;font-weight:700}
    .columns{display:flex;gap:6px;height:180px}
    .column{position:relative;display:grid;grid-template-rows:1fr auto;gap:8px;flex:1;min-width:0;border-radius:10px;outline-offset:2px}
    .column:focus-visible{outline:2px solid var(--turq)} .column:hover,.column:focus-visible{background:var(--orchid-soft)}
    .track{display:flex;flex-direction:column;justify-content:flex-end;align-items:center;gap:5px;border-bottom:1px solid #d9d0e2}
    .track b{font-size:13px} .track i{width:min(24px,64%);border-radius:4px 4px 0 0;background:#7d4a9c;transform-origin:bottom;animation:grow .7s cubic-bezier(.2,.8,.2,1) backwards}
    .tick{overflow:hidden;color:var(--text-soft);font-size:12px;text-align:center}
    .tip{position:absolute;z-index:2;bottom:calc(100% + 4px);left:50%;display:grid;padding:8px 12px;border-radius:10px;background:var(--ink);color:#fff;font-size:12px;white-space:nowrap;opacity:0;pointer-events:none;transform:translate(-50%,4px);transition:.15s}
    .column:first-child .tip{left:0;transform:translateY(4px)} .column:last-child .tip{left:auto;right:0;transform:translateY(4px)}
    .tip strong{font-size:15px} .column:hover .tip,.column:focus-visible .tip{opacity:1}
    .stack{display:flex;gap:2px;height:22px;overflow:hidden;border-radius:6px;transform-origin:left;animation:widen .8s cubic-bezier(.2,.8,.2,1) backwards} .stack i{min-width:6px;flex-basis:0}
    .legend,.ranking{display:grid;gap:11px;margin:18px 0 0;padding:0;list-style:none;font-size:14px}
    .legend li{display:flex;align-items:center;gap:9px} .legend i{width:11px;height:11px;border-radius:4px} .legend b{margin-left:auto} .legend small{width:44px;color:var(--text-soft);font-size:13px;text-align:right}
    .ranking{gap:15px;margin-top:0} .ranking li{display:grid;grid-template-columns:1fr auto;gap:6px 12px} .ranking span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
    .ranking em{grid-column:1/-1;height:8px;border-radius:4px;background:#f1ecf5} .ranking em i{display:block;height:100%;border-radius:0 4px 4px 0;background:#0a9c9e;transform-origin:left;animation:widen .8s cubic-bezier(.2,.8,.2,1) backwards}
    details{margin-top:22px;font-size:14px} summary{width:max-content;color:var(--violet);font-weight:700;cursor:pointer} table{margin-top:12px;border-collapse:collapse} th,td{padding:7px 26px 7px 0;border-bottom:1px solid var(--line);text-align:left} td:last-child{font-variant-numeric:tabular-nums}
    .none{margin:24px 0 0;padding-top:20px;border-top:1px solid var(--line);color:var(--text-soft)}
    @keyframes grow{from{transform:scaleY(0)}} @keyframes widen{from{transform:scaleX(0)}}
    @media(max-width:1180px){.plots{grid-template-columns:1fr 1fr}.plots figure:first-child{grid-column:1/-1}}
    @media(max-width:720px){header{display:block}.figures{grid-template-columns:1fr 1fr;gap:22px 0}.figures>div:nth-child(odd){padding-left:0;border:0}.plots{grid-template-columns:minmax(0,1fr)}.plots figure:first-child{grid-column:auto}}
    @media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
  `]
})
export class StayStatsComponent {
  @Input({ required: true }) data!: StayStats;
  @Input() heading = 'Statistiques'; @Input() caption = ''; @Input() emptyText = '';
  @Input() monthsTitle = ''; @Input() partsTitle = ''; @Input() rankTitle = '';
  get total(): number { return this.data.parts.reduce((n, p) => n + p.value, 0); }
  percent(value: number): number { return Math.round(value / this.total * 100); }
  top(rows: { value: number }[]): number { return Math.max(1, ...rows.map(r => r.value)); }
}
