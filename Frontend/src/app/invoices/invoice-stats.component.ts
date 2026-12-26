import { Component, ElementRef, EventEmitter, OnInit, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../auth.service';
import { Dashboard, InvoicesService, InvoiceStatus } from './invoices.service';

type PeriodFilter = 'all' | 'month' | '30d' | 'year';
interface Tip { x: number; y: number; title: string; rows: { label: string; value: string; color?: string }[]; }
const RADIUS = 70, CIRCUMFERENCE = 2 * Math.PI * RADIUS, GAP = 2, MAX_VISITORS = 8;

/** Statistiques de facturation : chiffres clés, anneau, histogramme et barres par visiteur (SVG et CSS). */
@Component({
  selector: 'app-invoice-stats', standalone: true, imports: [FormsModule],
  templateUrl: './invoice-stats.component.html', styleUrls: ['./invoices-shared.css', './invoice-stats.component.css']
})
export class InvoiceStatsComponent implements OnInit {
  @Output() openInvoice = new EventEmitter<number>();

  data: Dashboard | null = null; loading = false; error = '';
  visitor = ''; period: PeriodFilter = 'all';
  options: { key: string; name: string }[] = [];
  tip: Tip | null = null; active: InvoiceStatus | null = null;
  periods: Dashboard['timeline'] = [];

  segments: { status: InvoiceStatus; dash: string; offset: number }[] = [];
  bars: { name: string; value: number; width: number }[] = [];
  ticks: { value: number; position: number }[] = [];
  private top = 1; private request = 0;
  readonly radius = RADIUS;
  readonly guest: boolean;

  constructor(private api: InvoicesService, private auth: AuthService, private host: ElementRef<HTMLElement>) {
    this.guest = api.guest;
    if (this.guest) this.visitor = 'id:' + this.userId();
  }
  ngOnInit(): Promise<void> { return this.load(); }

  /** Identifiant Keycloak de la personne connectée (champ « sub » du jeton). */
  private userId(): string {
    try { return JSON.parse(atob(this.auth.token!.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))).sub ?? 'inconnu'; }
    catch { return 'inconnu'; }
  }
  private from(): string {
    if (this.period === 'all') return '';
    const d = new Date();
    if (this.period === 'month') d.setDate(1);
    if (this.period === '30d') d.setDate(d.getDate() - 29);
    if (this.period === 'year') d.setMonth(0, 1);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}T00:00:00`;
  }

  async load(): Promise<void> {
    const request = ++this.request;
    this.loading = true; this.error = ''; this.tip = null;
    try {
      const data = await this.api.dashboard(this.visitor, this.from());
      if (request !== this.request) return; // un filtre plus récent a été choisi
      this.data = data;
      if (!this.visitor && this.period === 'all') this.options = data.visitors.map(v => ({ key: v.key, name: v.name })).sort((a, b) => a.name.localeCompare(b.name));
      this.prepare(data);
      setTimeout(() => { // petit écran : montrer d'abord la période la plus récente
        const area = this.host.nativeElement.querySelector('.scroll');
        if (area) area.scrollLeft = area.scrollWidth;
      });
    } catch (e) {
      if (request === this.request) { this.error = await this.api.describe(e); this.data = null; }
    } finally { if (request === this.request) this.loading = false; }
  }
  reset(): Promise<void> { if (!this.guest) this.visitor = ''; this.period = 'all'; return this.load(); }
  get periodText(): string { return { all: 'Toutes les périodes', month: 'Ce mois', '30d': '30 derniers jours', year: 'Cette année' }[this.period]; }
  initials(name: string): string { return name.split(/\s+/).slice(0, 2).map(w => w[0] ?? '').join('').toUpperCase(); }
  select(key: string): Promise<void> { this.visitor = key; return this.load(); }
  get visitorName(): string {
    return this.options.find(o => o.key === this.visitor)?.name ?? this.data?.visitors[0]?.name ?? 'ce visiteur';
  }

  // --- Géométrie des graphiques ---
  private prepare(data: Dashboard): void {
    const total = data.totals.invoiceCount, shown = data.byStatus.filter(s => s.count);
    const gap = shown.length > 1 ? GAP : 0;
    let start = 0;
    this.segments = shown.map(s => {
      const length = s.count / total * CIRCUMFERENCE, segment = { status: s.status, dash: `${Math.max(length - gap, 1)} ${CIRCUMFERENCE}`, offset: -start };
      start += length;
      return segment;
    });

    // Les mois vides du début sont réduits à deux, pour ne pas étirer le graphique.
    const first = data.timeline.findIndex(p => p.count);
    this.periods = data.granularity === 'DAY' || first < 0 ? data.timeline : data.timeline.slice(Math.max(0, Math.min(first - 2, data.timeline.length - 3)));

    const step = this.niceStep(Math.max(0, ...data.timeline.map(p => p.billed)));
    this.top = step * 4;
    this.ticks = [4, 3, 2, 1, 0].map(n => ({ value: step * n, position: n * 25 }));

    const ranked = data.visitors.filter(v => v.billed > 0);
    const list = ranked.slice(0, MAX_VISITORS).map(v => ({ name: v.name, value: v.billed }));
    if (ranked.length > MAX_VISITORS) list.push({ name: 'Autres', value: ranked.slice(MAX_VISITORS).reduce((sum, v) => sum + v.billed, 0) });
    const max = Math.max(1, ...list.map(v => v.value));
    this.bars = list.map(v => ({ ...v, width: v.value / max * 100 }));
  }
  /** Quart d'axe arrondi (1, 2, 2,5 ou 5 × 10ⁿ), pour des graduations lisibles. */
  private niceStep(max: number): number {
    if (max <= 0) return 25;
    const raw = max / 4, power = Math.pow(10, Math.floor(Math.log10(raw)));
    return ([1, 2, 2.5, 5].find(n => n * power >= raw) ?? 10) * power;
  }
  height(value: number): number { return value / this.top * 100; }
  get daily(): boolean { return this.data?.granularity === 'DAY'; }
  /** Au-dessus des barres : chaque mois, ou seulement le jour le plus haut. */
  labelled(billed: number): boolean {
    return billed > 0 && (!this.daily || billed === Math.max(...this.data!.timeline.map(p => p.billed)));
  }

  // --- Textes ---
  number(value: number, digits = 2): string { return value.toLocaleString('fr-FR', { minimumFractionDigits: digits, maximumFractionDigits: digits }); }
  axis(value: number): string { return value.toLocaleString('fr-FR', { maximumFractionDigits: 2 }); }
  money(value: number): string { return this.number(value) + ' TND'; }
  label(status: string): string { return ({ ISSUED: 'Émises', PAID: 'Payées', CANCELLED: 'Annulées' } as Record<string, string>)[status] ?? status; }
  statusOne(status: string): string { return ({ ISSUED: 'Émise', PAID: 'Payée', CANCELLED: 'Annulée' } as Record<string, string>)[status] ?? status; }
  date(value: string): string { return value.slice(0, 10).split('-').reverse().join('/'); }
  periodLabel(start: string, long = false): string {
    const [y, m, d] = start.split('-').map(Number), day = new Date(y, m - 1, d);
    if (this.daily) return long ? day.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' }) : `${d}/${m}`;
    return day.toLocaleDateString('fr-FR', long ? { month: 'long', year: 'numeric' } : { month: 'short', year: '2-digit' });
  }
  /** Sur 31 jours, une date sur cinq suffit sous l'axe. */
  showDate(index: number): boolean { return !this.daily || index % 5 === 0; }

  // --- Infobulle (survol et clavier) ---
  show(event: Event, title: string, rows: Tip['rows']): void {
    const box = (event.currentTarget as Element).getBoundingClientRect();
    const x = event instanceof MouseEvent ? event.clientX : box.left + box.width / 2;
    this.tip = { x: Math.min(Math.max(x, 120), window.innerWidth - 120), y: Math.max(box.top, 110), title, rows };
  }
  hide(): void { this.tip = null; this.active = null; }
  showStatus(event: Event, status: InvoiceStatus): void {
    this.active = status;
    const s = this.data!.byStatus.find(x => x.status === status)!;
    this.show(event, this.label(status), [{ label: 'Factures', value: `${s.count} (${s.percent} %)` }, { label: 'Montant', value: this.money(s.amount) }]);
  }
  showPeriod(event: Event, p: Dashboard['timeline'][number]): void {
    this.show(event, this.periodLabel(p.start, true), [{ label: 'Facturé', value: this.money(p.billed), color: 'billed' },
      { label: 'Encaissé', value: this.money(p.paid), color: 'paid' }, { label: 'Factures', value: String(p.count) }]);
  }
}
