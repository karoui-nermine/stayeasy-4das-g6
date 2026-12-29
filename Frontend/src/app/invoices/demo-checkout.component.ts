import { Component, OnInit } from '@angular/core';
import { IconComponent } from './icon.component';
import { Invoice, InvoicesService } from './invoices.service';

/** Page de paiement simulée, utilisée tant qu'aucune clé Mollie n'est configurée. */
@Component({
  selector: 'app-demo-checkout', standalone: true, imports: [IconComponent],
  template: `
  <main>
    <svg viewBox="0 0 1000 200" preserveAspectRatio="none" aria-hidden="true"><path fill="#ffffff12" d="M0 120C160 30 300 50 480 110s330 40 520-40v130H0Z"/><path fill="#1b6a7680" d="M0 160c200-60 380 0 560-20s300-50 440 10v50H0Z"/></svg>
    <section>
      <span class="mode"><app-icon name="card" [size]="16"/>Paiement simulé · mode démo</span>
      @if (error) { <h1>Paiement impossible</h1><p role="alert">{{error}}</p><a href="/payment-return">Retour aux factures</a> }
      @else { @if (invoice; as i) {
        <h1>{{amount}}</h1><p>Facture {{i.invoiceNumber}} · {{i.customerName}}</p>
        @if (i.status === 'ISSUED') {
          <button class="pay" type="button" [disabled]="busy" (click)="finish('paid')">{{busy ? 'Traitement…' : 'Payer ' + amount}}</button>
          <button type="button" [disabled]="busy" (click)="finish('canceled')">Annuler et revenir au site</button>
        } @else { <p>Cette facture n'est plus à payer.</p><a href="/payment-return">Retour aux factures</a> }
        <small>Page de démonstration : aucune carte n'est demandée et aucun argent n'est débité. Avec une clé de test dans .env, la page de Mollie s'ouvre à la place.</small>
      } @else { <p>Chargement du paiement…</p> } }
    </section>
  </main>`,
  styles: [`
    main{position:relative;display:grid;place-items:center;min-height:100vh;padding:24px;overflow:hidden;background:radial-gradient(70% 90% at 100% 0,#1b6a76,transparent 62%),linear-gradient(120deg,#1d0d30,#2f1650 50%,#5d3380)}
    svg[preserveAspectRatio]{position:absolute;inset:auto 0 0;width:100%;height:34%}
    section{position:relative;display:grid;gap:14px;width:min(430px,100%);padding:34px;border-radius:26px;background:#fff;box-shadow:0 30px 70px #12071f80;text-align:center;animation:up .6s cubic-bezier(.2,.8,.2,1) backwards}
    .mode{justify-self:center;display:inline-flex;align-items:center;gap:8px;padding:7px 14px;border-radius:20px;background:#fdf1df;color:#8a5208;font-size:13px;font-weight:700}
    h1{margin:8px 0 0;font-size:38px;letter-spacing:-1px;color:var(--ink)}
    p{margin:0 0 8px;color:var(--text-soft)}
    button,a{padding:14px 18px;border:1px solid var(--line);border-radius:14px;background:#fff;color:var(--violet);font:inherit;font-weight:700;text-decoration:none;cursor:pointer;transition:transform .2s}
    .pay{border:0;background:linear-gradient(135deg,#4a2766,#7a4691);color:#fff}
    button:hover:not(:disabled){transform:translateY(-1px)} button:disabled{opacity:.55;cursor:wait}
    button:focus-visible,a:focus-visible{outline:3px solid #2a9d9f;outline-offset:2px}
    small{color:var(--text-soft)}
    @keyframes up{from{opacity:0;transform:translateY(24px)}}
    @media(prefers-reduced-motion:reduce){section{animation:none}}
  `]
})
export class DemoCheckoutComponent implements OnInit {
  invoice: Invoice | null = null; busy = false; error = '';
  private readonly paymentId = new URLSearchParams(window.location.search).get('paiement') ?? '';
  constructor(private api: InvoicesService) {}
  get amount(): string {
    return `${this.invoice!.totalAmount.toLocaleString('fr-FR', { minimumFractionDigits: 2 })} ${this.invoice!.currency}`;
  }
  async ngOnInit(): Promise<void> {
    try { this.invoice = await this.api.verifyMollie(this.paymentId); } catch (e) { this.error = await this.api.describe(e); }
  }
  async finish(result: 'paid' | 'canceled'): Promise<void> {
    this.busy = true;
    try { await this.api.finishDemo(this.paymentId, result); window.location.assign('/payment-return'); }
    catch (e) { this.error = await this.api.describe(e); this.busy = false; }
  }
}
