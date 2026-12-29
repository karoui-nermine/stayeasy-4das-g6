import { Component, OnInit } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../auth.service';
import { PromotionService } from '../promotion.service';
import { IconComponent, IconName } from './icon.component';
import { Dashboard, DeadLetters, Invoice, InvoiceLine, InvoicesService, InvoiceStatus, LineInput, OnlinePayment, Reservation } from './invoices.service';
import { InvoiceStatsComponent } from './invoice-stats.component';
import { PromoCodesComponent } from './promo-codes.component';
import { CountUpDirective } from '../dashboard.component';

interface Column { status: InvoiceStatus; label: string; icon: IconName; total: number; items: Invoice[]; }
const COLUMNS: { status: InvoiceStatus; label: string; icon: IconName }[] = [
  { status: 'ISSUED', label: 'Émises', icon: 'clock' }, { status: 'PAID', label: 'Payées', icon: 'check' }, { status: 'CANCELLED', label: 'Annulées', icon: 'close' }];
/** Étape du paysage : une facture posée sur la dune, d'autant plus haute que son montant est grand. */
interface Stop { invoice: Invoice; x: number; y: number; }
const COLUMN_SIZE = 5, PAGE_SIZE = 10, TRAIL_SIZE = 7;
type View = 'home' | 'stats' | 'list' | 'detail' | 'create' | 'reservation' | 'promo' | 'tools';
const LAST_PAYMENT = 'stayeasy.lastMolliePayment';

@Component({
  selector: 'app-invoices', standalone: true, imports: [FormsModule, NgTemplateOutlet, IconComponent, InvoiceStatsComponent, PromoCodesComponent, CountUpDirective],
  templateUrl: './invoices.component.html', styleUrls: ['./invoices-shared.css', './invoices.component.css']
})
export class InvoicesComponent implements OnInit {
  /** Vrai quand Mollie vient de renvoyer l'utilisateur sur /payment-return. */
  readonly paymentReturn = window.location.pathname === '/payment-return';

  view: View = 'home'; busy = false; error = ''; info = '';
  confirmation: { text: string; run: () => Promise<void> } | null = null;

  invoices: Invoice[] = []; summary: Dashboard | null = null; loaded = false;
  display: 'columns' | 'table' = 'columns'; page = 0;
  filters = this.emptyFilters();
  private limits: Partial<Record<InvoiceStatus, number>> = {};
  readonly statuses = COLUMNS;

  invoice: Invoice | null = null;
  payment: OnlinePayment | null = null;
  returnPaymentId = '';
  newLine: LineInput = this.emptyLine();
  editedLine: (LineInput & { id: number }) | null = null;
  discount = { type: 'percent', value: null as number | null };
  paymentRef = ''; cancelReason = ''; promoCode = '';

  form = this.emptyForm(); idempotencyKey = '';
  reservations: Reservation[] | null = null;
  private invoiceByReservation = new Map<number, Invoice>();
  simulation = this.emptySimulation();

  testMail = ''; dead: DeadLetters | null = null;

  readonly guest: boolean;
  constructor(private api: InvoicesService, private auth: AuthService, private promotions: PromotionService) { this.guest = api.guest; }

  async ngOnInit(): Promise<void> {
    if (this.paymentReturn) this.returnPaymentId = localStorage.getItem(LAST_PAYMENT) ?? '';
    await this.load();
    if (this.returnPaymentId) await this.verify(this.returnPaymentId); // retour de Mollie : vérification immédiate
    if (this.paymentReturn) window.history.replaceState(null, '', '/'); // une seule vérification automatique
  }

  // --- Outils communs ---
  /** Exécute un appel en affichant l'attente, puis le succès ou l'erreur du backend. */
  private async run(task: () => Promise<string | void>): Promise<void> {
    if (this.busy) return;
    this.busy = true; this.error = ''; this.info = '';
    try { this.info = (await task()) || ''; }
    catch (e) { this.error = await this.api.describe(e); }
    finally { this.busy = false; }
  }
  ask(text: string, run: () => Promise<void>): void { this.error = ''; this.info = ''; this.confirmation = { text, run }; }
  async confirm(): Promise<void> { const c = this.confirmation; this.confirmation = null; await c?.run(); }
  private emptyLine(): LineInput { return { description: '', quantity: 1, unitPrice: 0 }; }
  private emptyForm() {
    return { customerName: '', customerEmail: '', reservationId: null as number | null, dueDate: '', discountType: 'percent',
      discountValue: null as number | null, lines: [this.emptyLine()] };
  }
  private emptySimulation() {
    return { reservationId: null as number | null, roomId: 101, customerName: '', customerEmail: '', startDate: '', endDate: '', totalPrice: null as number | null };
  }
  money(value: number | null | undefined, currency = 'TND'): string {
    return `${(value ?? 0).toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ${currency}`;
  }
  date(value: string | null | undefined): string {
    if (!value) return '—';
    const [day, time] = value.split('T');
    return `${day.split('-').reverse().join('/')} ${(time ?? '').slice(0, 5)}`.trim();
  }
  statusLabel(status: string): string { return ({ ISSUED: 'Émise', PAID: 'Payée', CANCELLED: 'Annulée' } as Record<string, string>)[status] ?? status; }
  go(view: View): void { this.view = view; this.error = ''; this.info = ''; this.confirmation = null; }

  // --- Vue d'ensemble et liste ---
  get head(): { title: string; text: string } {
    const heads: Record<View, [string, string]> = {
      home: this.guest ? ['Tes factures, en un coup d\'œil', 'Vois ce qu\'il te reste à payer, règle en ligne et garde tes PDF.'] : ['Pilote chaque facture', 'Crée, encaisse et contrôle toutes les factures StayEasy au même endroit.'],
      list: [this.guest ? 'Mes factures' : 'Toutes les factures', 'Une colonne par statut. Ouvre une facture pour voir tout le détail.'],
      stats: ['Statistiques', this.guest ? 'Tes dépenses et tes paiements en chiffres.' : 'Les montants facturés, encaissés et impayés.'],
      detail: [this.invoice?.invoiceNumber ?? 'Facture', this.invoice ? `${this.invoice.customerName} · ${this.money(this.invoice.totalAmount, this.invoice.currency)}` : ''],
      create: ['Nouvelle facture', 'Saisis le client et les lignes : la taxe et le total se calculent seuls.'],
      reservation: ['Réservations à facturer', 'Crée une facture à partir d\'une réservation enregistrée.'],
      promo: ['Codes promo', 'Crée des remises et suis leurs utilisations.'],
      tools: ['Outils', 'E-mail de test, contrôle des échéances et messages en erreur.']
    };
    const [title, text] = heads[this.view];
    return { title, text };
  }
  /** Compteurs calculés par le service sur toutes les factures visibles par la personne connectée. */
  count(status: InvoiceStatus): number | string { return this.summary ? this.summary.byStatus.find(s => s.status === status)?.count ?? 0 : '…'; }
  get lastTile(): { value: string; label: string } {
    const t = this.summary?.totals;
    if (this.guest) return { value: t ? this.money(t.unpaid).replace(',00 ', ' ') : '…', label: 'À payer' };
    return { value: !t ? '…' : t.paymentRate === null ? '—' : t.paymentRate + ' %', label: 'Taux de paiement' };
  }
  private async refresh(): Promise<void> {
    const [invoices, summary] = await Promise.all([this.api.all(), this.api.dashboard('', '').catch(() => null)]);
    this.invoices = invoices.sort((a, b) => b.id - a.id); this.summary = summary; this.loaded = true;
    this.drawTrail();
  }
  // --- Paysage, anneau et trajet ---
  trail: { stops: Stop[]; line: string; front: string; back: string } | null = null;
  private drawTrail(): void {
    const items = [...this.invoices].sort((a, b) => a.createdAt.localeCompare(b.createdAt)).slice(-TRAIL_SIZE);
    if (!items.length) { this.trail = null; return; }
    const max = Math.max(...items.map(i => i.totalAmount), 1);
    const stops = items.map((invoice, n) => ({ invoice, x: items.length === 1 ? 500 : 80 + n * 840 / (items.length - 1), y: 215 - 105 * invoice.totalAmount / max }));
    const curve = (shift: number, scale: number) => {
      const points = [{ x: 0, y: 225 }, ...stops, { x: 1000, y: 225 }].map(p => ({ x: p.x, y: 235 - (235 - p.y) * scale - shift }));
      return points.slice(1).reduce((path, p, n) => {
        const from = points[n], middle = (from.x + p.x) / 2;
        return `${path} C${middle} ${from.y} ${middle} ${p.y} ${p.x} ${p.y}`;
      }, `M0 ${points[0].y}`);
    };
    const line = curve(0, 1);
    this.trail = { stops, line, front: `${line} V300 H0Z`, back: `${curve(38, .55)} V300 H0Z` };
  }
  /** Parts de l'anneau, en pourcentage du nombre de factures. */
  get ring(): { status: InvoiceStatus; size: number; offset: number }[] {
    const counts = COLUMNS.map(c => ({ status: c.status, count: Number(this.count(c.status)) || 0 })).filter(c => c.count);
    const total = counts.reduce((sum, c) => sum + c.count, 0), gap = counts.length > 1 ? 3 : 0;
    let start = 0;
    return counts.map(c => { const part = c.count / total * 100, offset = -start; start += part; return { status: c.status, size: part - gap, offset }; });
  }
  /** Avancement entre la création et l'échéance, de 0 à 100. */
  progress(i: Invoice): number {
    if (i.status !== 'ISSUED') return 100;
    if (!i.dueDate) return 50;
    const start = Date.parse(i.createdAt), end = Date.parse(i.dueDate);
    return Math.round(Math.min(96, Math.max(6, (Date.now() - start) / Math.max(1, end - start) * 100)));
  }
  remaining(i: Invoice): string {
    if (i.status === 'PAID') return 'Payée le ' + this.date(i.paidAt);
    if (i.status === 'CANCELLED') return i.cancelledAt ? 'Annulée le ' + this.date(i.cancelledAt) : 'Annulée';
    if (!i.dueDate) return 'Sans échéance';
    const minutes = Math.round((Date.parse(i.dueDate) - Date.now()) / 60000);
    if (minutes <= 0) return 'Échéance dépassée';
    const days = Math.floor(minutes / 1440), hours = Math.floor(minutes % 1440 / 60);
    return days ? `Encore ${days} j ${hours} h pour payer` : hours ? `Encore ${hours} h ${minutes % 60} min pour payer` : `Encore ${minutes} min pour payer`;
  }
  /** Étapes affichées en haut du détail. */
  steps(i: Invoice): { label: string; text: string; icon: IconName; done: boolean }[] {
    const last = i.status === 'PAID' ? { label: 'Payée', text: this.date(i.paidAt), icon: 'check' as IconName, done: true }
      : i.status === 'CANCELLED' ? { label: 'Annulée', text: this.date(i.cancelledAt), icon: 'close' as IconName, done: true }
      : { label: 'Paiement attendu', text: i.dueDate ? 'avant le ' + this.date(i.dueDate) : 'sans échéance', icon: 'card' as IconName, done: false };
    return [{ label: 'Créée', text: this.date(i.createdAt), icon: 'receipt', done: true },
      { label: 'Envoyée', text: i.sentAt ? this.date(i.sentAt) : 'pas encore', icon: 'arrow', done: !!i.sentAt }, last];
  }
  load(): Promise<void> { return this.run(() => this.refresh()); }
  /** Factures à payer dont l'échéance est la plus proche. */
  get nextDue(): Invoice[] {
    return this.invoices.filter(i => i.status === 'ISSUED').sort((a, b) => (a.dueDate ?? '9').localeCompare(b.dueDate ?? '9')).slice(0, 3);
  }
  get shown(): Invoice[] {
    const f = this.filters, words = f.search.trim().toLowerCase();
    return this.invoices.filter(i => (!f.status || i.status === f.status)
      && (!words || `${i.invoiceNumber} ${i.customerName} ${i.customerEmail ?? ''} ${i.reservationId ?? ''}`.toLowerCase().includes(words))
      && (f.minAmount == null || i.totalAmount >= f.minAmount) && (f.maxAmount == null || i.totalAmount <= f.maxAmount)
      && (!f.from || i.createdAt.slice(0, 10) >= f.from) && (!f.to || i.createdAt.slice(0, 10) <= f.to));
  }
  get columns(): Column[] {
    const shown = this.shown;
    return COLUMNS.filter(c => !this.filters.status || c.status === this.filters.status).map(c => {
      const items = shown.filter(i => i.status === c.status);
      return { ...c, total: items.length, items: items.slice(0, this.limits[c.status] ?? COLUMN_SIZE) };
    });
  }
  more(status: InvoiceStatus): void { this.limits[status] = (this.limits[status] ?? COLUMN_SIZE) + 10; }
  get pages(): number { return Math.max(1, Math.ceil(this.shown.length / PAGE_SIZE)); }
  get rows(): Invoice[] { return this.shown.slice(this.page * PAGE_SIZE, (this.page + 1) * PAGE_SIZE); }
  filtered(): void { this.page = 0; this.limits = {}; }
  private emptyFilters() {
    return { search: '', status: '' as InvoiceStatus | '', minAmount: null as number | null, maxAmount: null as number | null, from: '', to: '' };
  }
  resetFilters(): void { this.filters = this.emptyFilters(); this.filtered(); }
  async goHome(): Promise<void> { this.go('home'); await this.load(); }
  async backToList(status?: InvoiceStatus): Promise<void> {
    if (status) { this.resetFilters(); this.filters.status = status; }
    this.go('list'); await this.load();
  }

  // --- Détail ---
  private show(invoice: Invoice): void {
    if (this.invoice?.id !== invoice.id) {
      this.payment = null; this.newLine = this.emptyLine(); this.discount = { type: 'percent', value: null };
      this.paymentRef = ''; this.cancelReason = '';
      this.promoCode = this.promotions.currentReward?.code ?? ''; // code gagné à la roue des escapades
    }
    this.invoice = invoice; this.editedLine = null; this.view = 'detail'; this.confirmation = null;
  }
  open(id: number): Promise<void> { return this.run(async () => this.show(await this.api.get(id))); }
  private change(task: (invoice: Invoice) => Promise<unknown>, message: string): Promise<void> {
    const invoice = this.invoice;
    if (!invoice) return Promise.resolve();
    return this.run(async () => { await task(invoice); this.show(await this.api.get(invoice.id)); return message; });
  }
  async addLine(): Promise<void> {
    await this.change(i => this.api.addLine(i.id, this.newLine), 'Ligne ajoutée, taxe et total recalculés.');
    if (!this.error) this.newLine = this.emptyLine();
  }
  editLine(line: InvoiceLine): void { this.editedLine = { id: line.id, description: line.description, quantity: line.quantity, unitPrice: line.unitPrice }; }
  saveLine(): Promise<void> {
    const { id, ...line } = this.editedLine!;
    return this.change(i => this.api.updateLine(i.id, id, line), 'Ligne modifiée, taxe et total recalculés.');
  }
  removeLine(line: InvoiceLine): void {
    this.ask(`Supprimer la ligne « ${line.description} » ?`, () => this.change(i => this.api.deleteLine(i.id, line.id), 'Ligne supprimée.'));
  }
  applyDiscount(): Promise<void> {
    const value = this.discount.value ?? 0;
    return this.change(i => this.api.update(i.id, this.discount.type === 'percent' ? { discountPercent: value } : { discountAmount: value }), 'Remise appliquée.');
  }
  applyPromoCode(): Promise<void> {
    return this.run(async () => {
      const i = await this.api.applyPromoCode(this.invoice!.id, this.promoCode);
      this.promotions.consume(this.promoCode);
      this.promoCode = ''; this.payment = null; this.show(i);
      return `Code ${i.promoCode} appliqué. Nouveau total : ${this.money(i.totalAmount, i.currency)}.`;
    });
  }
  removePromoCode(): Promise<void> {
    return this.run(async () => {
      const i = await this.api.removePromoCode(this.invoice!.id);
      this.payment = null; this.show(i);
      return `Code promo retiré. Total : ${this.money(i.totalAmount, i.currency)}.`;
    });
  }
  pdf(id: number, number: string): Promise<void> {
    return this.run(async () => {
      const href = URL.createObjectURL(await this.api.pdf(id));
      const link = document.createElement('a');
      link.href = href; link.download = `facture-${number}.pdf`; link.click();
      setTimeout(() => URL.revokeObjectURL(href), 10000);
      return `PDF de ${number} téléchargé.`;
    });
  }
  duplicate(): Promise<void> {
    return this.run(async () => {
      const copy = await this.api.action(this.invoice!.id, 'duplicate');
      this.show(copy);
      return `Copie créée : ${copy.invoiceNumber}.`;
    });
  }
  markSent(): Promise<void> { return this.change(i => this.api.action(i.id, 'mark-sent'), 'Facture marquée comme envoyée.'); }
  pay(): Promise<void> { return this.change(i => this.api.action(i.id, 'pay', { paymentRef: this.paymentRef || null }), 'Facture payée.'); }
  cancel(): Promise<void> { return this.change(i => this.api.action(i.id, 'cancel', { reason: this.cancelReason }), 'Facture annulée.'); }
  remove(): void {
    const invoice = this.invoice!;
    this.ask(`Supprimer définitivement la facture ${invoice.invoiceNumber} ?`, () => this.run(async () => {
      await this.api.remove(invoice.id);
      this.invoice = null; this.view = 'list'; await this.refresh();
      return `Facture ${invoice.invoiceNumber} supprimée.`;
    }));
  }
  payOnline(): Promise<void> {
    return this.goToMollie(this.invoice!);
  }
  /** Bouton « Payer » de la liste : crée le paiement puis ouvre la page Mollie. */
  goToMollie(invoice: Invoice): Promise<void> {
    return this.run(async () => {
      if (invoice.gatewayPaymentRef) { // un paiement déjà réussi ne doit pas être refait
        const checked = await this.api.verifyMollie(invoice.gatewayPaymentRef);
        if (checked.status !== 'ISSUED') { this.show(checked); return this.paymentMessage(checked); }
      }
      let payment: OnlinePayment;
      try { payment = await this.api.payOnline(invoice.id); }
      catch (e) { // déjà payée (409) : on confirme le paiement au lieu d'afficher une erreur
        const fresh = (e as { status?: number }).status === 409 ? await this.api.get(invoice.id) : null;
        if (!fresh?.gatewayPaymentRef) throw e;
        const checked = await this.api.verifyMollie(fresh.gatewayPaymentRef);
        this.show(checked); return this.paymentMessage(checked);
      }
      localStorage.setItem(LAST_PAYMENT, payment.paymentId);
      window.location.assign(payment.checkoutUrl); // page Mollie, ou page de démonstration sans clé Mollie
      return 'Ouverture de la page de paiement…';
    });
  }
  verify(paymentId: string): Promise<void> {
    return this.run(async () => {
      const invoice = await this.api.verifyMollie(paymentId);
      this.returnPaymentId = ''; this.show(invoice);
      return this.paymentMessage(invoice);
    });
  }
  private paymentMessage(invoice: Invoice): string {
    if (invoice.status === 'PAID') return 'Paiement confirmé : facture payée.';
    if (invoice.status === 'CANCELLED') return 'Cette facture est annulée : le paiement ne peut plus être pris en compte.';
    const reasons: Record<string, string> = { failed: 'Paiement refusé.', canceled: 'Paiement abandonné.', expired: 'Paiement expiré.' };
    const reason = reasons[invoice.gatewayPaymentStatus ?? ''];
    return reason ? `${reason} La facture n'est pas payée : tu peux réessayer avec « Payer ».` : "Paiement en cours : il n'est pas encore confirmé. Vérifie à nouveau dans un instant.";
  }

  // --- Création ---
  startCreate(): void { this.form = this.emptyForm(); this.idempotencyKey = crypto.randomUUID(); this.go('create'); }
  create(): Promise<void> {
    const f = this.form;
    const body: Record<string, unknown> = { userId: this.auth.username, customerName: f.customerName, customerEmail: f.customerEmail || null,
      reservationId: f.reservationId || null, dueDate: f.dueDate || null, lines: f.lines };
    if (f.discountValue) body[f.discountType === 'percent' ? 'discountPercent' : 'discountAmount'] = f.discountValue;
    return this.run(async () => {
      const response = await this.api.create(body, this.idempotencyKey);
      const number = response.body!.invoiceNumber;
      this.createdId = response.body!.id;
      return response.status === 201 ? `Facture ${number} créée (201).` : `Facture ${number} déjà existante (200) : aucun doublon créé.`;
    });
  }
  createdId: number | null = null;

  // --- Réservations ---
  startReservation(): Promise<void> { this.simulation = this.emptySimulation(); this.go('reservation'); return this.loadReservations(); }
  loadReservations(): Promise<void> {
    return this.run(async () => {
      const [reservations, invoices] = await Promise.all([this.api.reservations(), this.api.all()]);
      this.reservations = reservations.sort((a, b) => b.id - a.id);
      this.invoiceByReservation = new Map(invoices.filter(i => i.reservationId).map(i => [i.reservationId!, i]));
    });
  }
  invoiceOf(reservation: Reservation): Invoice | undefined { return this.invoiceByReservation.get(reservation.id); }
  reservationStatus(status: string): string { return ({ PENDING: 'En attente', CONFIRMED: 'Confirmée', REJECTED: 'Refusée', CANCELLED: 'Annulée' } as Record<string, string>)[status] ?? status; }
  invoiceReservation(id: number): Promise<void> {
    return this.run(async () => { const i = await this.api.fromReservation(id); this.show(i); return `Facture ${i.invoiceNumber} créée depuis la réservation ${i.reservationId}.`; });
  }
  simulate(): Promise<void> {
    const s = this.simulation, id = s.reservationId!;
    return this.run(async () => {
      await this.api.simulateReservation({ ...s, userId: this.auth.username, customerName: s.customerName || null, customerEmail: s.customerEmail || null });
      // La facture est créée de façon asynchrone par le consommateur RabbitMQ.
      for (let attempt = 0; attempt < 8; attempt++) {
        await new Promise(resolve => setTimeout(resolve, 700));
        try { this.show(await this.api.byReservation(id)); return `Événement RabbitMQ traité : facture de la réservation ${id}.`; } catch { /* pas encore créée */ }
      }
      return "Événement publié, mais la facture n'est pas encore visible. Regarde la liste ou les messages en erreur.";
    });
  }

  // --- Outils ---
  sendTestMail(): Promise<void> { return this.run(async () => `E-mail de test : ${(await this.api.sendTestMail(this.testMail)).result}`); }
  overdue(): Promise<void> {
    return this.run(async () => {
      const r = await this.api.runOverdueCheck();
      return `Contrôle terminé : ${r.cancelledCount} annulée(s), ${r.paidDetectedCount} paiement(s) détecté(s), ${r.emailsSentCount} e-mail(s) envoyé(s), ${r.errorCount} erreur(s).`;
    });
  }
  loadDead(): Promise<void> { return this.run(async () => { this.dead = await this.api.deadLetters(); }); }
  requeue(): void {
    this.ask('Rejouer tous les messages en erreur ?', () => this.run(async () => {
      const r = await this.api.requeueDeadLetters(); this.dead = await this.api.deadLetters(); return `${r.requeued} message(s) rejoué(s).`;
    }));
  }
}
