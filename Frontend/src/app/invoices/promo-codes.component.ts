import { Component, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InvoicesService, PromoCode } from './invoices.service';

/** Onglet du propriétaire : créer des codes promo, suivre leurs utilisations, les activer ou les désactiver. */
@Component({
  selector: 'app-promo-codes', standalone: true, imports: [FormsModule],
  templateUrl: './promo-codes.component.html', styleUrls: ['./invoices-shared.css', './promo-codes.component.css']
})
export class PromoCodesComponent implements OnInit {
  codes: PromoCode[] | null = null; busy = false; error = ''; info = '';
  form = this.emptyForm();

  constructor(private api: InvoicesService) {}
  ngOnInit(): Promise<void> { return this.run(() => this.load()); }

  get today(): string {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
  private emptyForm() {
    return { code: '', type: 'percent', value: null as number | null, startDate: '', endDate: '', maxUses: null as number | null };
  }
  private async load(): Promise<void> { this.codes = await this.api.promoCodes(); }
  private async run(task: () => Promise<string | void>): Promise<void> {
    if (this.busy) return;
    this.busy = true; this.error = ''; this.info = '';
    try { this.info = (await task()) || ''; }
    catch (e) { this.error = await this.api.describe(e); }
    finally { this.busy = false; }
  }
  create(): Promise<void> {
    const f = this.form;
    return this.run(async () => {
      const created = await this.api.createPromoCode({ code: f.code, startDate: f.startDate || null, endDate: f.endDate || null, maxUses: f.maxUses || null,
        [f.type === 'percent' ? 'discountPercent' : 'discountAmount']: f.value });
      this.form = this.emptyForm();
      await this.load();
      return `Code ${created.code} créé. Tu peux le donner à tes visiteurs.`;
    });
  }
  toggle(p: PromoCode): Promise<void> {
    return this.run(async () => {
      await this.api.setPromoCodeActive(p.code, !p.active);
      await this.load();
      return `Code ${p.code} ${p.active ? 'désactivé' : 'activé'}.`;
    });
  }
  discount(p: PromoCode): string {
    const n = (v: number, digits: number) => v.toLocaleString('fr-FR', { minimumFractionDigits: digits, maximumFractionDigits: 2 });
    return p.discountPercent != null ? `${n(p.discountPercent, 0)} %` : `${n(p.discountAmount!, 2)} TND`;
  }
  date(value: string): string { return value.split('-').reverse().join('/'); }
  label(p: PromoCode): string {
    return { ACTIVE: 'Actif', DISABLED: 'Désactivé', NOT_STARTED: 'Pas encore valable', EXPIRED: 'Expiré', EXHAUSTED: 'Épuisé' }[p.state];
  }
}
