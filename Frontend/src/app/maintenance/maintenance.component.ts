import { Component, HostListener, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MaintenanceService } from './maintenance.service';
import { MtIconComponent } from './mt-icon.component';
import { FlowDiagramComponent } from './flow-diagram.component';
import {
  ApiError, AppNotification, HTTP_CODES, Maintenance, MaintenanceDetails, MaintenanceForm,
  MaintenancePriority, MaintenanceStats, MaintenanceStatus, MaintenanceType, PRIORITY_INFO, PRIORITY_ORDER,
  Room, STATUS_INFO, STATUS_ORDER, SystemStatus, TECHNICIANS, TYPE_INFO, TYPE_ORDER, canMoveTo
} from './maintenance.models';
import {
  FlowAction, FlowTrace, NodeId, createTrace, explainError, fail, finishCheck, succeed, warnStep
} from './maintenance-flow';

type GuideTab = 'demo' | 'feign' | 'rabbit' | 'cycle' | 'codes';
interface Toast { id: number; kind: 'ok' | 'err'; title: string; text: string; }

/** Onglet « Démo pas à pas » : l'ordre conseillé pour présenter le projet. */
const DEMO_STEPS: { t: string; x: string }[] = [
  { t: 'Tout lancer', x: 'XAMPP → MySQL Start, puis LANCER-StayEasy.bat (attendre « Tout est prêt »). Les 7 pastilles en haut de la page doivent être vertes.' },
  { t: 'Créer une demande (chambre existante)', x: 'Signaler un problème → choisir une chambre → Envoyer. Résultat 201, statut PENDING, et la vérification montre la chambre EN_MAINTENANCE.' },
  { t: 'Scénario 1 en erreur : chambre 999', x: 'Signaler un problème → « Saisir un ID » → 999. OpenFeign reçoit 404 d’Accommodation : la demande est refusée (404).' },
  { t: 'Règle métier : démarrer sans technicien', x: 'Glisser une carte « En attente » sans technicien vers « En cours » → 409. Puis Affecter tech-01 → Démarrer → 200.' },
  { t: 'Scénario 2 : terminer l’intervention', x: 'Bouton Terminer → maintenance.completed part dans RabbitMQ → la vérification affiche la notification reçue par user-01.' },
  { t: 'Le prouver dans RabbitMQ', x: 'Ouvrir localhost:15672 (guest / guest) → Queues → notification.queue : 1 consommateur, compteurs Publish / Deliver qui augmentent.' },
  { t: 'Panne d’Accommodation : 503', x: 'Fermer la fenêtre Accommodation, puis créer une demande → 503 (Feign ne joint plus la chambre). Relancer ensuite Accommodation.' },
  { t: 'Eureka et load balancing', x: 'Ouvrir localhost:8761 : 4 services UP. Avec une 2e instance (port 8093), « vu par maintenance:… » alterne à chaque Actualiser.' },
];

const sleep = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));

/**
 * Page « Maintenance » du frontend StayEasy.
 *
 *  - Tableau Kanban des demandes (une colonne par statut), avec glisser-déposer.
 *  - Formulaire de signalement (scénario 1 : la chambre est vérifiée par OpenFeign).
 *  - Fiche détaillée : chambre lue chez Accommodation, technicien, actions, notifications reçues.
 *  - Panneau « Coulisses » : le trajet animé de chaque requête dans l'architecture.
 *  - Guide : démo pas à pas, les 2 scénarios, le cycle de vie, les codes HTTP.
 */
@Component({
  selector: 'app-maintenance',
  standalone: true,
  imports: [CommonModule, FormsModule, MtIconComponent, FlowDiagramComponent],
  templateUrl: './maintenance.component.html',
  styleUrls: ['./maintenance.component.scss'],
})
export class MaintenanceComponent implements OnInit {
  // Libellés utilisés par le template
  readonly statusOrder = STATUS_ORDER;
  readonly statusInfo = STATUS_INFO;
  readonly typeOrder = TYPE_ORDER;
  readonly typeInfo = TYPE_INFO;
  readonly priorityOrder = PRIORITY_ORDER;
  readonly priorityInfo = PRIORITY_INFO;
  readonly technicians = TECHNICIANS;
  readonly httpCodes = HTTP_CODES;
  readonly demoSteps = DEMO_STEPS;

  // Données
  items: Maintenance[] = [];
  stats: MaintenanceStats | null = null;
  system: SystemStatus | null = null;
  systemError: ApiError | null = null;
  health: Partial<Record<NodeId, boolean>> = { angular: true };
  rooms: Room[] = [];
  roomsError = '';
  loading = false;
  loadError: ApiError | null = null;
  trace: FlowTrace | null = null;
  busy = new Set<number>();

  // Filtres
  search = '';
  typeFilter: MaintenanceType | 'ALL' = 'ALL';
  priorityFilter: MaintenancePriority | 'ALL' = 'ALL';

  // Formulaire de création
  createOpen = false;
  form: MaintenanceForm = this.emptyForm();
  manualRoom = false;
  submitting = false;
  formError = '';

  // Fiche détaillée
  selected: Maintenance | null = null;
  details: MaintenanceDetails | null = null;
  detailsError: ApiError | null = null;
  technicianId = '';
  editing = false;
  editForm = { title: '', description: '', type: 'AUTRE' as MaintenanceType, priority: 'MEDIUM' as MaintenancePriority };
  confirmDelete = false;
  inbox: AppNotification[] = [];
  inboxError = '';

  // Glisser-déposer
  dragged: Maintenance | null = null;
  dropTarget: MaintenanceStatus | null = null;

  // Divers
  guideTab: GuideTab = 'demo';
  demoDone = new Set<number>();
  toasts: Toast[] = [];
  private toastId = 1;

  constructor(public api: MaintenanceService) {}

  async ngOnInit(): Promise<void> {
    await this.refresh(true);
    void this.loadRooms();
  }

  // =====================================================================
  //  Chargement
  // =====================================================================

  /** Relit les demandes + les chiffres clés. withTrace = afficher le trajet dans les Coulisses. */
  async refresh(withTrace = false): Promise<void> {
    this.loading = true;
    const trace = withTrace ? createTrace('list', 'Chargement des demandes', 'GET', '/api/maintenances') : null;
    if (trace) this.trace = trace;
    try {
      const [items, stats] = await Promise.all([this.api.list(), this.api.stats()]);
      this.items = items;
      this.stats = stats;
      this.loadError = null;
      if (trace) {
        const call = this.lastCall('GET', '/api/maintenances');
        succeed(trace, call?.status ?? 200, call?.ms ?? null,
          `${items.length} demande(s) lue(s) dans MySQL. Chemin : Angular → Gateway → Eureka → Maintenance → MySQL.`);
      }
      if (this.selected) {
        this.selected = items.find(m => m.id === this.selected!.id) ?? null;
      }
    } catch (e) {
      this.loadError = e as ApiError;
      if (trace) fail(trace, e as ApiError, this.lastCall('GET', '/api/maintenances')?.ms ?? null);
    } finally {
      this.loading = false;
    }
    void this.loadSystem();
  }

  /** État de l'architecture (pastilles vertes / rouges). */
  async loadSystem(): Promise<void> {
    try {
      this.system = await this.api.system();
      this.systemError = null;
    } catch (e) {
      this.system = null;
      this.systemError = e as ApiError;
    }
    this.health = this.computeHealth();
  }

  /** Chambres d'Accommodation, pour choisir la chambre dans le formulaire. */
  async loadRooms(): Promise<void> {
    try {
      this.rooms = await this.api.rooms();
      this.roomsError = '';
    } catch (e) {
      this.rooms = [];
      this.roomsError = (e as ApiError).message;
    }
  }

  private computeHealth(): Partial<Record<NodeId, boolean>> {
    const s = this.system;
    if (!s) {
      const gatewayDown = this.systemError?.status === 0;
      return { angular: true, gateway: !gatewayDown, ...(gatewayDown ? {} : { maintenance: false }) };
    }
    const registered = (name: string) => s.eureka.some(x => x.name === name && x.instances.length > 0);
    return {
      angular: true, gateway: true, maintenance: true,
      eureka: s.eureka.length > 0,
      mysql: s.database === 'UP',
      rabbitmq: s.rabbitmq === 'UP',
      accommodation: registered('accommodation'),
      notification: registered('notification'),
    };
  }

  // =====================================================================
  //  Actions (chacune affiche son trajet dans les Coulisses)
  // =====================================================================

  /** Exécute un appel, anime son trajet, et affiche un message d'erreur clair si besoin. */
  private async run<T>(o: {
    action: FlowAction; label: string; method: string; path: string; id?: number;
    ctx?: { roomId?: number; reporterId?: string };
    call: () => Promise<T>; ok: (result: T) => string;
  }): Promise<{ trace: FlowTrace; ok: boolean; result: T | null; error: ApiError | null }> {
    const trace = createTrace(o.action, o.label, o.method, o.path, o.ctx);
    this.trace = trace;
    if (o.id) this.busy.add(o.id);
    try {
      const result = await o.call();
      const call = this.lastCall(o.method, o.path);
      succeed(trace, call?.status ?? 200, call?.ms ?? null, o.ok(result));
      return { trace, ok: true, result, error: null };
    } catch (e) {
      const error = e as ApiError;
      fail(trace, error, this.lastCall(o.method, o.path)?.ms ?? null);
      this.toast('err', error.status ? `Erreur ${error.status}` : 'Pas de réponse', error.message);
      return { trace, ok: false, result: null, error };
    } finally {
      if (o.id) this.busy.delete(o.id);
    }
  }

  /** POST /api/maintenances : scénario 1 (OpenFeign) + événement maintenance.created. */
  async submitCreate(): Promise<void> {
    this.formError = '';
    const f = this.form;
    if (!f.title.trim()) { this.formError = 'Donnez un titre au problème.'; return; }
    if (!f.roomId || f.roomId < 1) { this.formError = 'Choisissez une chambre (ou saisissez son numéro d’ID).'; return; }
    if (!f.reporterId.trim()) { this.formError = 'Indiquez qui signale le problème (ex. user-01).'; return; }
    const roomId = Number(f.roomId);

    this.submitting = true;
    const r = await this.run({
      action: 'create', label: 'Signalement d’un problème', method: 'POST', path: '/api/maintenances',
      ctx: { roomId }, call: () => this.api.create({ ...f, title: f.title.trim(), roomId }),
      ok: m => `Demande #${m.id} créée en PENDING. Accommodation a confirmé que la chambre ${roomId} existe (OpenFeign).`,
    });
    this.submitting = false;

    if (!r.ok || !r.result) {
      this.formError = r.error ? `${explainError(r.error)} — « ${r.error.message} »` : '';
      return;
    }
    const created = r.result;
    if (created.roomSyncPending) {
      warnStep(r.trace, 'PUT /api/rooms', 'Accommodation n’a pas pu être mis à jour : roomSyncPending = true (la demande reste valide).');
    }
    this.toast('ok', `Demande #${created.id} créée`, 'Statut PENDING. Prochaine étape : affecter un technicien.');
    this.createOpen = false;
    this.form = this.emptyForm();
    await this.refresh();
    void this.loadRooms();

    // Vérification : la chambre est-elle bien EN_MAINTENANCE chez Accommodation ?
    try {
      const room = await this.api.room(roomId);
      finishCheck(r.trace, room.status === 'EN_MAINTENANCE' ? 'ok' : 'warn',
        `Chambre ${room.number ?? roomId} : statut « ${room.status} » chez Accommodation.`);
    } catch (e) {
      finishCheck(r.trace, 'warn', 'Impossible de relire la chambre : ' + (e as ApiError).message);
    }
  }

  /** PATCH /{id}/assign */
  async assign(m: Maintenance, technicianId: string): Promise<void> {
    const tech = technicianId.trim();
    if (!tech) { this.toast('err', 'Technicien manquant', 'Choisissez ou saisissez un identifiant (ex. tech-01).'); return; }
    const r = await this.run({
      action: 'assign', label: `Affecter ${tech} à la demande #${m.id}`, method: 'PATCH',
      path: `/api/maintenances/${m.id}/assign`, id: m.id,
      call: () => this.api.assign(m.id, tech),
      ok: () => `${this.techName(tech)} est affecté(e). La demande peut maintenant démarrer.`,
    });
    if (r.ok) { this.toast('ok', 'Technicien affecté', `${this.techName(tech)} → demande #${m.id}`); await this.afterChange(r.result as Maintenance); }
  }

  /** PATCH /{id}/status {IN_PROGRESS} */
  async start(m: Maintenance): Promise<void> {
    const r = await this.run({
      action: 'start', label: `Démarrer l’intervention #${m.id}`, method: 'PATCH',
      path: `/api/maintenances/${m.id}/status`, id: m.id,
      call: () => this.api.changeStatus(m.id, 'IN_PROGRESS'),
      ok: () => 'Statut IN_PROGRESS : le technicien est sur place.',
    });
    if (r.ok) { this.toast('ok', 'Intervention démarrée', `Demande #${m.id} → En cours`); await this.afterChange(r.result as Maintenance); }
  }

  /** PATCH /{id}/status {CANCELLED} */
  async cancel(m: Maintenance): Promise<void> {
    const r = await this.run({
      action: 'cancel', label: `Annuler la demande #${m.id}`, method: 'PATCH',
      path: `/api/maintenances/${m.id}/status`, id: m.id, ctx: { roomId: m.roomId },
      call: () => this.api.changeStatus(m.id, 'CANCELLED'),
      ok: () => `Demande annulée. La chambre ${m.roomId} redevient DISPONIBLE (OpenFeign).`,
    });
    if (r.ok) {
      if ((r.result as Maintenance).roomSyncPending) warnStep(r.trace, 'PUT /api/rooms', 'Accommodation injoignable : roomSyncPending = true.');
      this.toast('ok', 'Demande annulée', `#${m.id} → Annulée`);
      await this.afterChange(r.result as Maintenance);
    }
  }

  /** Glisser une carte vers « En attente » : toujours refusé par le backend (409). */
  async reopen(m: Maintenance): Promise<void> {
    await this.run({
      action: 'reopen', label: `Remettre la demande #${m.id} en attente`, method: 'PATCH',
      path: `/api/maintenances/${m.id}/status`, id: m.id,
      call: () => this.api.changeStatus(m.id, 'PENDING'), ok: () => 'Statut PENDING.',
    });
  }

  /** PATCH /{id}/complete : scénario 2 (RabbitMQ) puis vérification chez Notification. */
  async complete(m: Maintenance): Promise<void> {
    // Notifications déjà présentes, pour reconnaître la nouvelle ensuite
    let known: Set<number> | null = null;
    try { known = new Set((await this.api.notifications(m.reporterId)).map(n => n.id)); } catch { known = null; }

    const r = await this.run({
      action: 'complete', label: `Terminer l’intervention #${m.id}`, method: 'PATCH',
      path: `/api/maintenances/${m.id}/complete`, id: m.id, ctx: { roomId: m.roomId, reporterId: m.reporterId },
      call: () => this.api.complete(m.id),
      ok: () => 'Intervention terminée. L’événement « maintenance.completed » est parti dans RabbitMQ…',
    });
    if (!r.ok) return;
    if ((r.result as Maintenance).roomSyncPending) warnStep(r.trace, 'PUT /api/rooms', 'Accommodation injoignable : roomSyncPending = true.');
    this.toast('ok', 'Intervention terminée', `#${m.id} → Terminée. Vérification de la notification…`);
    await this.afterChange(r.result as Maintenance);
    await this.verifyNotification(r.trace, m.reporterId, known);
  }

  /** Interroge Notification jusqu'à voir arriver le message (preuve du scénario RabbitMQ). */
  private async verifyNotification(trace: FlowTrace, reporterId: string, known: Set<number> | null): Promise<void> {
    for (let attempt = 0; attempt < 8; attempt++) {
      await sleep(700);
      let list: AppNotification[];
      try {
        list = await this.api.notifications(reporterId);
      } catch {
        warnStep(trace, 'notification.queue', 'Notification ne répond pas : le message attend dans notification.queue.');
        finishCheck(trace, 'warn', 'Notification est arrêté. Pas grave : RabbitMQ garde le message dans la file, '
          + 'il sera traité au redémarrage. C’est l’avantage de l’asynchrone.');
        trace.summary = 'Maintenance a terminé sans attendre Notification : le message patiente dans RabbitMQ.';
        return;
      }
      const fresh = list.filter(n => !known || !known.has(n.id)).sort((a, b) => b.id - a.id)[0];
      if (fresh) {
        finishCheck(trace, 'ok', `Notification #${fresh.id} reçue par ${reporterId} : « ${fresh.title ?? fresh.message ?? ''} ».`);
        trace.summary = `Chaîne complète : Maintenance → RabbitMQ → Notification. ${reporterId} a été prévenu(e).`;
        if (this.selected?.reporterId === reporterId) this.inbox = list;
        this.toast('ok', 'Notification reçue', `${reporterId} : « ${fresh.title ?? 'Intervention terminée'} »`);
        return;
      }
    }
    warnStep(trace, 'notification.queue', 'Aucun message consommé pour le moment.');
    finishCheck(trace, 'warn', 'Pas de nouvelle notification après 5 s : vérifiez que Notification tourne (port 8086).');
  }

  /** PUT /{id} */
  async saveEdit(m: Maintenance): Promise<void> {
    const r = await this.run({
      action: 'update', label: `Modifier la demande #${m.id}`, method: 'PUT', path: `/api/maintenances/${m.id}`, id: m.id,
      call: () => this.api.update(m.id, { ...this.editForm, title: this.editForm.title.trim() }),
      ok: () => 'Modifications enregistrées dans MySQL.',
    });
    if (r.ok) { this.editing = false; this.toast('ok', 'Demande modifiée', `#${m.id}`); await this.afterChange(r.result as Maintenance); }
  }

  /** DELETE /{id} */
  async remove(m: Maintenance): Promise<void> {
    const r = await this.run({
      action: 'delete', label: `Supprimer la demande #${m.id}`, method: 'DELETE', path: `/api/maintenances/${m.id}`, id: m.id,
      ctx: { roomId: m.roomId },
      call: () => this.api.remove(m.id),
      ok: () => m.status === 'PENDING' || m.status === 'IN_PROGRESS'
        ? `Demande supprimée. Elle était active : la chambre ${m.roomId} redevient DISPONIBLE.`
        : 'Demande supprimée (elle était déjà clôturée : la chambre n’est pas modifiée).',
    });
    if (r.ok) {
      if (m.status === 'COMPLETED' || m.status === 'CANCELLED') {
        const s = r.trace.steps.find(x => x.title.startsWith('PUT /api/rooms'));
        if (s) { s.state = 'skip'; s.note = 'Pas d’appel : la demande était déjà clôturée.'; }
      }
      this.toast('ok', 'Demande supprimée', `#${m.id}`);
      this.closeDetails();
      await this.refresh();
      void this.loadRooms();
    }
  }

  /** Après une action réussie : on relit la liste, et la fiche si elle est ouverte. */
  private async afterChange(updated: Maintenance): Promise<void> {
    await this.refresh();
    if (this.selected?.id === updated.id) {
      this.selected = this.items.find(m => m.id === updated.id) ?? updated;
      try { this.details = await this.api.details(updated.id); } catch { /* la fiche garde l'ancienne chambre */ }
    }
    void this.loadRooms();
  }

  // =====================================================================
  //  Fiche détaillée
  // =====================================================================

  async openDetails(m: Maintenance, focusAssign = false): Promise<void> {
    this.selected = m;
    this.details = null;
    this.detailsError = null;
    this.editing = false;
    this.confirmDelete = false;
    this.technicianId = m.assignedTechnicianId ?? (focusAssign ? 'tech-01' : '');
    void this.loadInbox(m.reporterId);
    const r = await this.run({
      action: 'details', label: `Fiche de la demande #${m.id}`, method: 'GET', path: `/api/maintenances/${m.id}/details`,
      ctx: { roomId: m.roomId }, call: () => this.api.details(m.id),
      ok: d => `Demande enrichie : la chambre ${d.room.number ?? d.room.id} vient d’Accommodation (OpenFeign).`,
    });
    if (this.selected?.id !== m.id) return;
    if (r.ok) this.details = r.result; else this.detailsError = r.error;
  }

  async loadInbox(userId: string): Promise<void> {
    this.inbox = [];
    this.inboxError = '';
    try {
      this.inbox = (await this.api.notifications(userId)).sort((a, b) => b.id - a.id);
    } catch (e) {
      this.inboxError = (e as ApiError).message;
    }
  }

  /** Touche Échap : ferme la fenêtre latérale ouverte. */
  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.createOpen) this.createOpen = false; else this.closeDetails();
  }

  closeDetails(): void {
    this.selected = null;
    this.details = null;
    this.editing = false;
    this.confirmDelete = false;
  }

  /** 1er clic : demande confirmation ; 2e clic : supprime. */
  deleteClick(m: Maintenance): void {
    if (this.confirmDelete) void this.remove(m); else this.confirmDelete = true;
  }

  explainErrorText(e: ApiError): string { return `${explainError(e)} (${e.message})`; }

  startEdit(m: Maintenance): void {
    this.editForm = { title: m.title, description: m.description ?? '', type: m.type, priority: m.priority };
    this.editing = true;
  }

  // =====================================================================
  //  Glisser-déposer entre les colonnes
  // =====================================================================

  onDragStart(event: DragEvent, m: Maintenance): void {
    this.dragged = m;
    event.dataTransfer?.setData('text/plain', String(m.id));
    if (event.dataTransfer) event.dataTransfer.effectAllowed = 'move';
  }

  onDragEnd(): void { this.dragged = null; this.dropTarget = null; }

  onDragLeave(status: MaintenanceStatus): void {
    if (this.dropTarget === status) this.dropTarget = null;
  }

  onDragOver(event: DragEvent, status: MaintenanceStatus): void {
    if (!this.dragged) return;
    event.preventDefault();
    this.dropTarget = status;
  }

  async onDrop(event: DragEvent, status: MaintenanceStatus): Promise<void> {
    event.preventDefault();
    const m = this.dragged;
    this.onDragEnd();
    if (!m || m.status === status) return;
    // On envoie TOUJOURS la demande au backend : c'est lui qui applique les règles (409 si interdit).
    switch (status) {
      case 'IN_PROGRESS': return this.start(m);
      case 'COMPLETED': return this.complete(m);
      case 'CANCELLED': return this.cancel(m);
      case 'PENDING': return this.reopen(m);
    }
  }

  /** Indice visuel pendant le glisser : colonne autorisée ou interdite par le cycle de vie. */
  dropHint(status: MaintenanceStatus): string {
    if (!this.dragged || this.dragged.status === status) return '';
    return canMoveTo(this.dragged.status, status) ? 'drop-ok' : 'drop-no';
  }

  // =====================================================================
  //  Affichage
  // =====================================================================

  get filtered(): Maintenance[] {
    const q = this.search.trim().toLowerCase();
    return this.items.filter(m =>
      (this.typeFilter === 'ALL' || m.type === this.typeFilter)
      && (this.priorityFilter === 'ALL' || m.priority === this.priorityFilter)
      && (!q || `#${m.id} ${m.title} ${m.description ?? ''} ${m.reporterId} ${m.assignedTechnicianId ?? ''} ${this.roomLabel(m.roomId)}`
        .toLowerCase().includes(q)));
  }

  /** Cartes d'une colonne : urgentes d'abord, puis les plus récentes. */
  column(status: MaintenanceStatus): Maintenance[] {
    const rank: Record<MaintenancePriority, number> = { HIGH: 0, MEDIUM: 1, LOW: 2 };
    return this.filtered.filter(m => m.status === status).sort((a, b) =>
      (status === 'PENDING' || status === 'IN_PROGRESS' ? rank[a.priority] - rank[b.priority] : 0)
      || (b.updatedAt ?? b.reportDate).localeCompare(a.updatedAt ?? a.reportDate));
  }

  /** Cartes affichées : les 4 premières, ou toutes si la colonne est dépliée. */
  readonly pageSize = 4;
  expanded = new Set<MaintenanceStatus>();
  visible(status: MaintenanceStatus): Maintenance[] {
    const all = this.column(status);
    return this.expanded.has(status) ? all : all.slice(0, this.pageSize);
  }
  toggleColumn(status: MaintenanceStatus): void {
    if (this.expanded.has(status)) this.expanded.delete(status); else this.expanded.add(status);
  }

  count(status: MaintenanceStatus): number { return this.stats?.byStatus?.[status] ?? 0; }

  get urgentOpen(): number {
    return this.items.filter(m => m.priority === 'HIGH' && (m.status === 'PENDING' || m.status === 'IN_PROGRESS')).length;
  }

  get typeBars(): { type: MaintenanceType; count: number; pct: number }[] {
    const by = this.stats?.byType;
    if (!by) return [];
    const max = Math.max(1, ...TYPE_ORDER.map(t => by[t] ?? 0));
    return TYPE_ORDER.map(t => ({ type: t, count: by[t] ?? 0, pct: ((by[t] ?? 0) / max) * 100 }));
  }

  get hasFilters(): boolean { return !!this.search || this.typeFilter !== 'ALL' || this.priorityFilter !== 'ALL'; }

  clearFilters(): void { this.search = ''; this.typeFilter = 'ALL'; this.priorityFilter = 'ALL'; }

  roomOf(id: number): Room | undefined { return this.rooms.find(r => r.id === id); }

  roomLabel(id: number): string {
    const room = this.roomOf(id);
    return room?.number ? `Chambre ${room.number}` : `Chambre #${id}`;
  }

  /** Version courte pour les cartes : « 101 » (ou « #12 » si la chambre est inconnue). */
  roomShort(id: number): string {
    return this.roomOf(id)?.number ?? `#${id}`;
  }

  techName(id: string | null | undefined): string {
    if (!id) return '';
    const t = TECHNICIANS.find(x => x.id === id);
    return t ? `${t.name} (${t.id})` : id;
  }

  /** « il y a 5 min », « il y a 2 h », « il y a 3 j » */
  ago(date: string | null | undefined): string {
    if (!date) return '';
    const minutes = Math.max(0, Math.round((Date.now() - new Date(date).getTime()) / 60000));
    if (minutes < 1) return 'à l’instant';
    if (minutes < 60) return `il y a ${minutes} min`;
    if (minutes < 60 * 24) return `il y a ${Math.round(minutes / 60)} h`;
    return `il y a ${Math.round(minutes / 1440)} j`;
  }

  fullDate(date: string | null | undefined): string {
    if (!date) return '—';
    return new Date(date).toLocaleString('fr-FR', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  }

  duration(minutes: number | null | undefined): string {
    if (minutes === null || minutes === undefined) return '—';
    if (minutes < 60) return `${minutes} min`;
    if (minutes < 1440) return `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
    return `${Math.floor(minutes / 1440)} j ${Math.floor((minutes % 1440) / 60)} h`;
  }

  /** Étape du cycle de vie atteinte (pour la frise de la fiche). */
  reached(m: Maintenance, step: MaintenanceStatus): boolean {
    const order: MaintenanceStatus[] = ['PENDING', 'IN_PROGRESS', 'COMPLETED'];
    if (m.status === 'CANCELLED') return step === 'PENDING' || step === 'CANCELLED';
    return order.indexOf(step) <= order.indexOf(m.status) && step !== 'CANCELLED';
  }

  isOpen(m: Maintenance): boolean { return m.status === 'PENDING' || m.status === 'IN_PROGRESS'; }

  eurekaInstances(name: string): string {
    return this.system?.eureka.find(s => s.name === name)?.instances.join(', ') ?? '';
  }

  toggleDemo(i: number): void {
    if (this.demoDone.has(i)) this.demoDone.delete(i); else this.demoDone.add(i);
  }

  openCreate(): void {
    this.createOpen = true;
    this.formError = '';
    void this.loadRooms();
  }

  pickRoom(room: Room): void { this.form.roomId = room.id; this.manualRoom = false; }

  scrollTo(id: string): void { document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }); }

  toast(kind: Toast['kind'], title: string, text: string): void {
    const t = { id: this.toastId++, kind, title, text };
    this.toasts = [...this.toasts, t].slice(-4);
    setTimeout(() => this.toasts = this.toasts.filter(x => x.id !== t.id), kind === 'err' ? 7000 : 4500);
  }

  trackById(_: number, m: { id: number }): number { return m.id; }

  private lastCall(method: string, path: string) {
    return this.api.calls.find(c => c.method === method && c.path === path);
  }

  private emptyForm(): MaintenanceForm {
    return { title: '', description: '', type: 'PLOMBERIE', priority: 'MEDIUM', roomId: null, reporterId: 'user-01' };
  }
}
