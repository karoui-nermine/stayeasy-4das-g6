import { Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams, HttpResponse } from '@angular/common/http';
import { firstValueFrom, Observable } from 'rxjs';
import { API_BASE_URL as API_BASE } from '../config';
import { AuthService } from '../auth.service';

export type InvoiceStatus = 'ISSUED' | 'PAID' | 'CANCELLED';
export interface InvoiceLine { id: number; lineType: 'ITEM' | 'FEE' | 'TAX'; description: string; quantity: number; unitPrice: number; lineTotal: number; }
export interface LineInput { description: string; quantity: number; unitPrice: number; }
export interface Invoice {
  id: number; invoiceNumber: string; reservationId: number | null; userId: string; ownerId: string | null;
  customerName: string; customerEmail: string | null; subtotal: number; discountAmount: number; promoCode?: string | null; taxAmount: number;
  totalAmount: number; currency: string; paymentRef: string | null; gatewayPaymentRef: string | null; gatewayPaymentStatus?: string | null; paymentLink: string | null;
  status: InvoiceStatus; dueDate: string | null; paidAt: string | null; cancelledAt: string | null; cancelReason: string | null;
  refundRequired: boolean; sentAt: string | null; cancellationMailSentAt: string | null; cancellationMailAttempts: number;
  createdAt: string; lines: InvoiceLine[];
}
/** Réservation enregistrée dans reservation-service. */
export interface Reservation {
  id: number; roomId: number; guestId: string; guestName: string | null; ownerId: string | null; checkIn: string; checkOut: string;
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED'; totalAmount: number | null; paymentId: string | null; expiresAt: string | null; cancelReason: string | null;
}
export interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number; }
export interface OnlinePayment { invoiceId: number; paymentId: string; checkoutUrl: string; currency: string; amount: number; }
export interface DashboardVisitor {
  key: string; name: string; reservationCount: number; invoiceCount: number; billed: number; paid: number; unpaid: number; cancelled: number;
}
/** Statistiques calculées par facturation-service sur toutes les factures. */
export interface Dashboard {
  totals: { invoiceCount: number; reservationCount: number; billed: number; paid: number; unpaid: number; cancelled: number; paymentRate: number | null };
  byStatus: { status: InvoiceStatus; count: number; amount: number; percent: number }[];
  granularity: 'DAY' | 'MONTH';
  timeline: { start: string; count: number; billed: number; paid: number }[];
  visitors: DashboardVisitor[];
  invoices: { id: number; invoiceNumber: string; reservationId: number | null; totalAmount: number; status: InvoiceStatus; createdAt: string }[];
}
/** Code promo créé par le propriétaire. */
export interface PromoCode {
  code: string; discountPercent: number | null; discountAmount: number | null; startDate: string | null; endDate: string; maxUses: number | null;
  uses: number; active: boolean; state: 'ACTIVE' | 'DISABLED' | 'NOT_STARTED' | 'EXPIRED' | 'EXHAUSTED';
}
export interface OverdueSummary { cancelledCount: number; paidDetectedCount: number; emailsSentCount: number; errorCount: number; }
export interface DeadLetters { queue: string; count: number; messages: string[]; }

/** Appels à facturation-service à travers la Gateway. */
@Injectable({ providedIn: 'root' })
export class InvoicesService {
  private readonly url = API_BASE + '/api/invoices';
  constructor(private http: HttpClient, private auth: AuthService) {}

  /** Voyageur : consulte et paie seulement ses factures (règle appliquée par le service). */
  get guest(): boolean { return !this.auth.hasRole('PROPRIETAIRE') && !this.auth.hasRole('ADMIN'); }

  private async run<T>(call: () => Observable<T>): Promise<T> {
    await this.auth.refresh();
    return firstValueFrom(call());
  }
  list(filters: Record<string, string | number>): Promise<Page<Invoice>> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(filters)) if (value !== '' && value !== null) params = params.set(key, String(value));
    return this.run(() => this.http.get<Page<Invoice>>(this.url, { params }));
  }
  get(id: number): Promise<Invoice> { return this.run(() => this.http.get<Invoice>(`${this.url}/${id}`)); }
  create(body: unknown, key: string): Promise<HttpResponse<Invoice>> {
    return this.run(() => this.http.post<Invoice>(this.url, body, { params: { idempotencyKey: key }, observe: 'response' }));
  }
  update(id: number, body: unknown): Promise<Invoice> { return this.run(() => this.http.put<Invoice>(`${this.url}/${id}`, body)); }
  remove(id: number): Promise<void> { return this.run(() => this.http.delete<void>(`${this.url}/${id}`)); }
  /** Action POST sur une facture : duplicate, mark-sent, pay, cancel. */
  action(id: number, name: string, body: unknown = {}): Promise<Invoice> {
    return this.run(() => this.http.post<Invoice>(`${this.url}/${id}/${name}`, body));
  }
  addLine(id: number, line: LineInput): Promise<InvoiceLine> { return this.run(() => this.http.post<InvoiceLine>(`${this.url}/${id}/lines`, line)); }
  updateLine(id: number, lineId: number, line: LineInput): Promise<InvoiceLine> {
    return this.run(() => this.http.put<InvoiceLine>(`${this.url}/${id}/lines/${lineId}`, line));
  }
  deleteLine(id: number, lineId: number): Promise<void> { return this.run(() => this.http.delete<void>(`${this.url}/${id}/lines/${lineId}`)); }
  reservations(): Promise<Reservation[]> { return this.run(() => this.http.get<Reservation[]>(API_BASE + '/api/reservations')); }
  /** Toutes les factures, page par page (100 au maximum par page). */
  async all(): Promise<Invoice[]> {
    const invoices: Invoice[] = [];
    for (let page = 0, pages = 1; page < pages; page++) {
      const result = await this.list({ page, size: 100 });
      invoices.push(...result.content); pages = result.totalPages;
    }
    return invoices;
  }
  fromReservation(id: number): Promise<Invoice> { return this.run(() => this.http.post<Invoice>(`${this.url}/from-reservation/${id}`, {})); }
  simulateReservation(body: unknown): Promise<unknown> {
    return this.run(() => this.http.post(`${this.url}/test/simulate-reservation-confirmed`, body));
  }
  byReservation(id: number): Promise<Invoice> { return this.run(() => this.http.get<Invoice>(`${this.url}/reservation/${id}`)); }
  payOnline(id: number): Promise<OnlinePayment> { return this.run(() => this.http.post<OnlinePayment>(`${this.url}/${id}/pay-online`, {})); }
  /** Page de démonstration : termine le paiement simulé. */
  finishDemo(paymentId: string, result: 'paid' | 'canceled'): Promise<Invoice> {
    return this.run(() => this.http.post<Invoice>(`${this.url}/mollie/demo/${encodeURIComponent(paymentId)}/${result}`, {}));
  }
  verifyMollie(paymentId: string): Promise<Invoice> {
    return this.run(() => this.http.get<Invoice>(`${this.url}/mollie/verify/${encodeURIComponent(paymentId)}`));
  }
  pdf(id: number): Promise<Blob> { return this.run(() => this.http.get(`${this.url}/${id}/pdf`, { responseType: 'blob' })); }
  dashboard(visitor: string, from: string): Promise<Dashboard> {
    const params: Record<string, string> = {};
    if (visitor) params['visitor'] = visitor;
    if (from) params['from'] = from;
    return this.run(() => this.http.get<Dashboard>(`${this.url}/stats/dashboard`, { params }));
  }
  promoCodes(): Promise<PromoCode[]> { return this.run(() => this.http.get<PromoCode[]>(`${this.url}/promo-codes`)); }
  createPromoCode(body: unknown): Promise<PromoCode> { return this.run(() => this.http.post<PromoCode>(`${this.url}/promo-codes`, body)); }
  setPromoCodeActive(code: string, active: boolean): Promise<PromoCode> {
    return this.run(() => this.http.patch<PromoCode>(`${this.url}/promo-codes/${encodeURIComponent(code)}`, { active }));
  }
  applyPromoCode(id: number, code: string): Promise<Invoice> { return this.run(() => this.http.post<Invoice>(`${this.url}/${id}/promo-code`, { code })); }
  removePromoCode(id: number): Promise<Invoice> { return this.run(() => this.http.delete<Invoice>(`${this.url}/${id}/promo-code`)); }
  sendTestMail(to: string): Promise<{ result: string }> {
    return this.run(() => this.http.post<{ result: string }>(`${this.url}/admin/send-test-mail`, null, { params: { to } }));
  }
  runOverdueCheck(): Promise<OverdueSummary> { return this.run(() => this.http.post<OverdueSummary>(`${this.url}/admin/run-overdue-check`, {})); }
  deadLetters(): Promise<DeadLetters> { return this.run(() => this.http.get<DeadLetters>(`${this.url}/admin/dead-letters`)); }
  requeueDeadLetters(): Promise<{ requeued: number }> {
    return this.run(() => this.http.post<{ requeued: number }>(`${this.url}/admin/dead-letters/requeue`, {}));
  }

  /** Message lisible : code HTTP + explication renvoyée par le backend. */
  async describe(e: unknown): Promise<string> {
    if (!(e instanceof HttpErrorResponse)) return e instanceof Error ? e.message : 'Erreur inconnue';
    if (e.status === 0) return 'La Gateway (port 9000) ne répond pas.';
    let body = e.error;
    if (body instanceof Blob) { try { body = JSON.parse(await body.text()); } catch { body = null; } }
    const labels: Record<number, string> = { 400: 'Données refusées', 401: 'Connexion requise', 403: 'Accès refusé', 404: 'Introuvable', 409: 'Conflit', 500: 'Erreur interne du service', 503: 'Service indisponible' };
    const detail = body?.message || (body?.error && body.error !== 'Internal Server Error' ? body.error : '');
    if (e.status === 409 && detail) return detail; // règle métier refusée : l'explication suffit
    return `Erreur ${e.status} · ${labels[e.status] ?? 'Échec'}${detail ? ' : ' + detail : ''}`;
  }
}
