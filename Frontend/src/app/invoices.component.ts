import { CommonModule } from '@angular/common';
import { Component, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { PromoReward, PromotionService } from './promotion.service';

interface Invoice {
  id: number;
  invoiceNumber: string;
  reservationId: number;
  customerName: string;
  subtotalAmount?: number;
  discountAmount?: number;
  discountPercent?: number;
  promoCode?: string | null;
  totalAmount: number;
  currency: string;
  status: string;
  expiresAt?: string;
  paidAt?: string;
}

@Component({
  selector: 'app-invoices',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <section class="invoices-page">
      <header class="heading">
        <div>
          <p class="eyebrow">Mon espace</p>
          <h2>Factures et paiement</h2>
          <p>Consultez vos factures et appliquez votre code promotionnel avant de confirmer le paiement.</p>
        </div>
        <button type="button" class="refresh" (click)="load()" [disabled]="loading">
          {{ loading ? 'Chargement…' : 'Actualiser' }}
        </button>
      </header>

      <p *ngIf="error" class="message error" role="alert">{{ error }}</p>
      <p *ngIf="success" class="message success" role="status">{{ success }}</p>

      <div *ngIf="loading" class="empty" role="status">Chargement des factures…</div>
      <div *ngIf="!loading && !invoices.length && !error" class="empty">
        Aucune facture n’est disponible pour votre compte.
      </div>

      <div class="invoice-grid" *ngIf="!loading && invoices.length">
        <article class="invoice-card" *ngFor="let invoice of invoices">
          <div class="invoice-top">
            <div>
              <span class="invoice-number">{{ invoice.invoiceNumber }}</span>
              <h3>Réservation #{{ invoice.reservationId }}</h3>
            </div>
            <span class="status" [class.pending]="invoice.status === 'PENDING'"
              [class.paid]="invoice.status === 'PAID'">{{ statusLabel(invoice.status) }}</span>
          </div>
          <div class="invoice-meta">
            <span>{{ invoice.customerName || 'Client StayEasy' }}</span>
            <span *ngIf="invoice.expiresAt">Échéance : {{ invoice.expiresAt | date:'mediumDate' }}</span>
          </div>
          <div class="amount-row">
            <span>Total{{ invoice.discountAmount ? ' après remise' : '' }}</span>
            <strong>{{ invoice.totalAmount | number:'1.2-2' }} {{ invoice.currency || 'TND' }}</strong>
          </div>
          <div class="discount-note" *ngIf="invoice.discountAmount">
            Code {{ invoice.promoCode }} · -{{ invoice.discountAmount | number:'1.2-2' }} {{ invoice.currency }}
          </div>
          <button *ngIf="invoice.status === 'PENDING'" type="button" class="pay-button"
            (click)="selectInvoice(invoice)">
            {{ selectedInvoiceId === invoice.id ? 'Fermer le paiement' : 'Payer cette facture' }}
          </button>
        </article>
      </div>

      <form *ngIf="selectedInvoice as invoice" class="checkout" (ngSubmit)="pay()">
        <div>
          <p class="eyebrow">Paiement sécurisé (simulation)</p>
          <h3>Facture {{ invoice.invoiceNumber }}</h3>
          <p>Montant initial : <strong>{{ invoice.subtotalAmount ?? invoice.totalAmount | number:'1.2-2' }} {{ invoice.currency }}</strong></p>
        </div>
        <label class="promo-field">
          <span>Code promotionnel</span>
          <input [(ngModel)]="promoCode" name="promoCode" placeholder="Ex. ESCAPE10" autocomplete="off">
        </label>
        <div class="checkout-total">
          <span *ngIf="discountPercent; else regularTotal">
            Remise de {{ discountPercent }} % · total après remise
          </span>
          <ng-template #regularTotal><span>Total à payer</span></ng-template>
          <strong>{{ previewTotal(invoice) | number:'1.2-2' }} {{ invoice.currency }}</strong>
        </div>
        <p class="promo-hint" *ngIf="promoCode.trim() && !discountPercent">
          Code non reconnu. Les codes disponibles sont ESCAPE10, ESCAPE15 et ESCAPE20.
        </p>
        <button class="confirm-button" type="submit" [disabled]="paying">
          {{ paying ? 'Confirmation…' : 'Confirmer le paiement' }}
        </button>
      </form>
    </section>
  `,
  styles: [`
    :host { display:block; color:#21152b; font-family:'Plus Jakarta Sans','Segoe UI',system-ui,sans-serif; }
    .invoices-page { padding:clamp(18px,3vw,34px); border:1px solid #eee5f2; border-radius:24px; background:linear-gradient(135deg,#fff,#fbf8fc); }
    .heading { display:flex; align-items:flex-start; justify-content:space-between; gap:20px; margin-bottom:22px; }
    .eyebrow { margin:0 0 6px; color:#9b5fb0; font-size:11px; font-weight:850; letter-spacing:.14em; text-transform:uppercase; }
    .heading h2 { margin:0; color:#4a2766; font-size:clamp(24px,3vw,34px); letter-spacing:-.035em; }
    .heading p:last-child { margin:8px 0 0; color:#756881; line-height:1.55; }
    .refresh,.pay-button,.confirm-button { min-height:43px; padding:10px 16px; border:0; border-radius:12px; cursor:pointer; font:inherit; font-weight:750; }
    .refresh { border:1px solid #e6d9ed; background:#fff; color:#4a2766; }
    .refresh:disabled,.confirm-button:disabled { cursor:wait; opacity:.65; }
    .invoice-grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(260px,1fr)); gap:15px; }
    .invoice-card { padding:18px; border:1px solid #e9deee; border-radius:18px; background:#fff; box-shadow:0 9px 25px #4a27660a; }
    .invoice-top { display:flex; justify-content:space-between; align-items:flex-start; gap:12px; }
    .invoice-number { color:#9771a7; font-size:11px; font-weight:800; letter-spacing:.08em; }
    .invoice-top h3 { margin:4px 0 0; color:#4a2766; font-size:17px; }
    .status { padding:5px 9px; border-radius:99px; background:#eeeaf1; color:#6f6477; font-size:11px; font-weight:800; }
    .status.pending { background:#fff1d9; color:#986000; }
    .status.paid { background:#e2f5ef; color:#24755c; }
    .invoice-meta { display:flex; flex-direction:column; gap:4px; margin:15px 0; color:#81778b; font-size:12px; }
    .amount-row,.checkout-total { display:flex; justify-content:space-between; align-items:center; gap:12px; padding:12px 0; border-top:1px solid #f0eaf3; color:#61566d; font-size:13px; }
    .amount-row strong,.checkout-total strong { color:#4a2766; font-size:18px; }
    .discount-note { margin:0 0 10px; color:#258175; font-size:12px; font-weight:700; }
    .pay-button,.confirm-button { width:100%; margin-top:10px; background:linear-gradient(90deg,#4a2766,#744393); color:#fff; }
    .checkout { display:grid; grid-template-columns:minmax(0,1fr) minmax(200px,.8fr); gap:8px 22px; align-items:end; margin-top:22px; padding:22px; border:1px solid #e8d9ef; border-radius:20px; background:linear-gradient(115deg,#f8f2fb,#eef8f6); }
    .checkout h3 { margin:0 0 8px; color:#4a2766; }
    .checkout p { margin:0; color:#756881; font-size:13px; }
    .promo-field { display:flex; flex-direction:column; gap:7px; color:#4a2766; font-size:12px; font-weight:800; }
    .promo-field input { min-height:45px; padding:10px 12px; border:1px solid #d9c8e3; border-radius:11px; outline-color:#9b5fb0; font:inherit; }
    .checkout-total { grid-column:1/-1; margin-top:5px; padding-bottom:0; border-top-color:#e5d8eb; }
    .confirm-button { grid-column:1/-1; justify-self:end; width:auto; min-width:220px; }
    .promo-hint { grid-column:1/-1; color:#a93226!important; font-size:12px!important; }
    .empty { padding:26px; border-radius:16px; background:#f7f2f9; color:#756881; text-align:center; }
    .message { margin:0 0 16px; padding:12px 15px; border-radius:12px; font-size:13px; }
    .error { border:1px solid #f2c9d2; background:#fff5f7; color:#a1264a; }
    .success { border:1px solid #bce6d6; background:#edfaf5; color:#24755c; }
    @media(max-width:650px) { .heading { flex-direction:column; } .checkout { grid-template-columns:1fr; } .checkout-total,.promo-hint,.confirm-button { grid-column:auto; } .confirm-button { width:100%; } }
  `]
})
export class InvoicesComponent implements OnInit {
  invoices: Invoice[] = [];
  loading = true;
  paying = false;
  error = '';
  success = '';
  selectedInvoiceId: number | null = null;
  promoCode = '';
  readonly initialReward: PromoReward | null = this.promotions.currentReward;

  constructor(
    private api: ApiService,
    private auth: AuthService,
    private promotions: PromotionService
  ) {}

  get selectedInvoice(): Invoice | null {
    return this.invoices.find(invoice => invoice.id === this.selectedInvoiceId) ?? null;
  }

  get discountPercent(): number | null {
    return this.promotions.discountPercent(this.promoCode);
  }

  ngOnInit(): void {
    this.promoCode = this.initialReward?.code ?? '';
    void this.load();
  }

  async load(): Promise<void> {
    this.loading = true;
    this.error = '';
    try {
      await this.auth.refresh();
      const ownerQuery = this.auth.hasRole('PROPRIETAIRE') ? 'ownerId' : 'userId';
      const query = encodeURIComponent(this.auth.subject ?? '');
      const invoices = await this.api.get<Invoice[]>(`/api/invoices?${ownerQuery}=${query}`);
      this.invoices = invoices ?? [];
    } catch (error: unknown) {
      this.error = this.errorMessage(error, 'Impossible de charger les factures.');
    } finally {
      this.loading = false;
    }
  }

  selectInvoice(invoice: Invoice): void {
    this.success = '';
    this.selectedInvoiceId = this.selectedInvoiceId === invoice.id ? null : invoice.id;
  }

  previewTotal(invoice: Invoice): number {
    const base = invoice.subtotalAmount ?? invoice.totalAmount;
    return this.discountPercent === null
      ? base
      : Math.round((base * (100 - this.discountPercent)) * 100) / 10000;
  }

  statusLabel(status: string): string {
    return status === 'PENDING' ? 'À payer' : status === 'PAID' ? 'Payée' : status;
  }

  async pay(): Promise<void> {
    const invoice = this.selectedInvoice;
    if (!invoice || this.paying) return;
    this.paying = true;
    this.error = '';
    this.success = '';
    try {
      await this.auth.refresh();
      const updated = await this.api.post<Invoice>(`/api/invoices/${invoice.id}/verify`, {
        promoCode: this.promoCode.trim() || null
      });
      if (updated.status === 'PAID') {
        this.invoices = this.invoices.map(item => item.id === updated.id ? updated : item);
        this.promotions.consume(this.promoCode);
        this.success = `Paiement confirmé pour ${updated.invoiceNumber}.`;
        this.selectedInvoiceId = null;
        this.promoCode = '';
      } else {
        this.invoices = this.invoices.map(item => item.id === updated.id ? updated : item);
        this.error = 'Cette facture a expiré et ne peut plus être payée.';
        this.selectedInvoiceId = null;
      }
    } catch (error: unknown) {
      this.error = this.errorMessage(error, 'Le paiement n’a pas pu être confirmé.');
    } finally {
      this.paying = false;
    }
  }

  private errorMessage(error: unknown, fallback: string): string {
    if (typeof error === 'object' && error !== null && 'error' in error) {
      const response = (error as { error?: { message?: string } }).error;
      if (response?.message) return response.message;
    }
    return fallback;
  }
}
