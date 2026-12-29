import { Component, HostListener, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MaintenanceService } from './maintenance.service';
import { MtIconComponent } from './mt-icon.component';
import { AuthService } from '../auth.service';
import {
  Accommodation, ApiError, AppNotification, Maintenance, MaintenanceDetails, MaintenanceForm, MaintenancePriority,
  MaintenanceStats, MaintenanceStatus, MaintenanceType, PRIORITY_INFO, PRIORITY_ORDER, Room,
  STATUS_INFO, STATUS_ORDER, Technician, TYPE_INFO, TYPE_ORDER, canMoveTo
} from './maintenance.models';

/** Les 2 pages de la rubrique (adresse : #maintenance et #maintenance/suivi). */
export type View = 'accueil' | 'suivi';
interface Toast { id: number; kind: 'ok' | 'err'; title: string; text: string; link: boolean; }

const PAGES: { id: View; icon: string; title: string; sub: string }[] = [
  { id: 'accueil', icon: 'layers', title: 'Vue d’ensemble', sub: 'Chiffres clés et raccourcis' },
  { id: 'suivi', icon: 'wrench', title: 'Suivi des interventions', sub: 'Toutes les demandes, par statut' },
];

/** Les 3 étapes d'une demande, illustrées par une photo (page Vue d'ensemble). */
const STEPS = [
  { photo: 'signaler', icon: 'bell', tone: 'amber', title: 'Le client signale',
    text: 'Une panne dans sa chambre : la demande arrive « En attente » et la chambre passe en réparation.',
    alt: 'Client touchant la tablette de la réception d’un hôtel' },
  { photo: 'technicien', icon: 'wrench', tone: 'violet', title: 'Un technicien intervient',
    text: 'Il est affecté à la demande puis démarre la réparation : la demande passe « En cours ».',
    alt: 'Technicien tenant un outil devant un mur d’outils' },
  { photo: 'notification', icon: 'check', tone: 'turq', title: 'Tout le monde est prévenu',
    text: 'Réparation terminée : la chambre redevient disponible ; le propriétaire et le technicien reçoivent une notification.',
    alt: 'Personne consultant son téléphone' },
];

/** Petit badge affiché sur chaque carte de chiffres clés. */
const STATUS_BADGE: Record<MaintenanceStatus, string> = {
  PENDING: 'À traiter', IN_PROGRESS: 'Sur place', COMPLETED: 'Réparées', CANCELLED: 'Clôturées',
};

const sleep = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));
const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

/**
 * Rubrique « Maintenance » du frontend StayEasy, en 2 pages reliées par des boutons :
 *
 *  1. Vue d'ensemble (#maintenance) : présentation, chiffres clés, accès rapide au suivi.
 *  2. Suivi des interventions (#maintenance/suivi) : tableau par statut (glisser-déposer),
 *     recherche et filtres, fiche détaillée de chaque demande.
 *  + le formulaire « Signaler un problème », disponible sur les 2 pages.
 */
@Component({
  selector: 'app-maintenance',
  standalone: true,
  imports: [CommonModule, FormsModule, MtIconComponent],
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
  technicians: Technician[] = [];
  techniciansError = '';
  readonly pages = PAGES;
  readonly steps = STEPS;
  readonly statusBadge = STATUS_BADGE;
  /** Ex. « Vendredi 18 décembre 2026 » */
  readonly today = capitalize(new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }));

  // Page affichée
  view: View = 'accueil';

  // Données
  items: Maintenance[] = [];
  stats: MaintenanceStats | null = null;
  homes: Accommodation[] = [];
  rooms: Room[] = [];
  roomsError = '';
  loading = false;
  loadError: ApiError | null = null;
  busy = new Set<number>();

  // Filtres
  search = '';
  typeFilter: MaintenanceType | 'ALL' = 'ALL';
  priorityFilter: MaintenancePriority | 'ALL' = 'ALL';

  // Formulaire de création
  createOpen = false;
  form: MaintenanceForm = this.emptyForm();
  accommodationId: number | null = null;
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

  // Carte dont la liste « Affecter » est ouverte
  assigning: number | null = null;

  // Glisser-déposer
  dragged: Maintenance | null = null;
  dropTarget: MaintenanceStatus | null = null;

  // Messages
  toasts: Toast[] = [];
  private toastId = 1;

  constructor(private api: MaintenanceService, public auth: AuthService) {}

  async ngOnInit(): Promise<void> {
    this.view = this.viewFromUrl();
    await this.refresh();
    void this.loadRooms();
    void this.loadTechnicians();
  }

  // =====================================================================
  //  Navigation entre les 2 pages
  // =====================================================================

  /** Ouvre une page : l'adresse change (#maintenance/suivi), donc le bouton Retour du navigateur marche. */
  go(view: View): void {
    this.createOpen = false;
    this.assigning = null;
    this.closeDetails();
    this.view = view;
    window.location.hash = view === 'suivi' ? 'maintenance/suivi' : 'maintenance';
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  @HostListener('window:hashchange')
  onHashChange(): void { this.view = this.viewFromUrl(); }

  private viewFromUrl(): View {
    return window.location.hash.split(/[/&]/)[1] === 'suivi' ? 'suivi' : 'accueil';
  }

  // =====================================================================
  //  Chargement
  // =====================================================================

  /** Relit les demandes et les chiffres clés. */
  async refresh(): Promise<void> {
    this.loading = true;
    try {
      const [items, stats] = await Promise.all([this.api.list(), this.api.stats()]);
      this.items = items;
      this.stats = stats;
      this.loadError = null;
      if (this.selected) this.selected = items.find(m => m.id === this.selected!.id) ?? null;
    } catch (e) {
      this.loadError = e as ApiError;
    } finally {
      this.loading = false;
    }
  }

  /** Hébergements et chambres du service Accommodation, pour choisir la chambre dans le formulaire. */
  async loadRooms(): Promise<void> {
    try {
      const [homes, rooms] = await Promise.all([this.api.accommodations(), this.api.rooms()]);
      this.homes = homes;
      this.rooms = rooms;
      this.roomsError = '';
      // un seul hébergement possible : il est choisi d'office
      if (!this.accommodationId && this.accommodations.length === 1) this.pickAccommodation(this.accommodations[0].id);
    } catch (e) {
      this.homes = [];
      this.rooms = [];
      this.roomsError = (e as ApiError).message;
    }
  }

  /** Un propriétaire ne voit que ses hébergements ; l'équipe technique les voit tous. */
  get accommodations(): Accommodation[] {
    return this.auth.hasRole('PROPRIETAIRE') ? this.homes.filter(a => a.ownerId === this.auth.userId) : this.homes;
  }

  get roomChoices(): Room[] { return this.rooms.filter(r => r.accommodationId === this.accommodationId); }

  pickAccommodation(id: number | null): void {
    this.accommodationId = id;
    this.form.roomId = null;
  }

  accommodationName(id: number | undefined): string {
    return this.homes.find(a => a.id === id)?.name ?? (id ? `#${id}` : '—');
  }

  // =====================================================================
  //  Actions
  // =====================================================================

  /** Exécute une action ; en cas d'erreur, affiche le message et renvoie null. */
  private async run<T>(id: number | null, call: () => Promise<T>): Promise<T | null> {
    if (id) this.busy.add(id);
    try {
      return await call();
    } catch (e) {
      const error = e as ApiError;
      this.toast('err', 'Action impossible', error.message, false);
      return null;
    } finally {
      if (id) this.busy.delete(id);
    }
  }

  /** Signaler un problème (création d'une demande). */
  async submitCreate(): Promise<void> {
    this.formError = '';
    const f = this.form;
    if (!f.title.trim()) { this.formError = 'Donnez un titre au problème.'; return; }
    if (!f.roomId || f.roomId < 1) { this.formError = 'Choisissez un hébergement puis une chambre.'; return; }

    this.submitting = true;
    try {
      const created = await this.api.create({ ...f, title: f.title.trim(), roomId: Number(f.roomId), reporterId: this.auth.userId });
      this.toast('ok', `Demande #${created.id} enregistrée`, this.canAssign ? 'Elle attend dans « En attente ». Prochaine étape : affecter un technicien.' : 'Le propriétaire ou l’administrateur va choisir le technicien.');
      this.createOpen = false;
      this.form = this.emptyForm();
      await this.refresh();
      void this.loadRooms();
    } catch (e) {
      this.formError = (e as ApiError).message;
    } finally {
      this.submitting = false;
    }
  }

  async assign(m: Maintenance, technicianId: string): Promise<void> {
    const tech = technicianId.trim();
    if (!tech) { this.toast('err', 'Technicien manquant', 'Choisissez un technicien dans la liste.', false); return; }
    const updated = await this.run(m.id, () => this.api.assign(m.id, tech));
    if (updated) { this.toast('ok', 'Technicien affecté', `${this.techName(tech)} → demande #${m.id}`); await this.afterChange(updated); }
  }

  /** Seuls le propriétaire et l'administrateur choisissent le technicien (la Gateway refuse aussi les autres). */
  get canAssign(): boolean {
    return this.auth.hasRole('PROPRIETAIRE') || this.auth.hasRole('ADMIN');
  }

  /** Bouton « Affecter » d'une carte : ouvre / ferme la liste des techniciens dans la carte. */
  toggleAssign(m: Maintenance): void {
    this.assigning = this.assigning === m.id ? null : m.id;
  }

  /** Un clic sur un technicien de la carte = affectation immédiate. */
  async quickAssign(m: Maintenance, technicianId: string): Promise<void> {
    this.assigning = null;
    await this.assign(m, technicianId);
  }

  async start(m: Maintenance): Promise<void> {
    const updated = await this.run(m.id, () => this.api.changeStatus(m.id, 'IN_PROGRESS'));
    if (updated) { this.toast('ok', 'Intervention démarrée', `Demande #${m.id} → En cours`); await this.afterChange(updated); }
  }

  async cancel(m: Maintenance): Promise<void> {
    const updated = await this.run(m.id, () => this.api.changeStatus(m.id, 'CANCELLED'));
    if (updated) { await this.afterChange(updated); this.toast('ok', 'Demande annulée', this.roomResult(updated)); }
  }

  /** Glisser une carte vers « En attente » : refusé (on ne revient jamais en arrière). */
  async reopen(m: Maintenance): Promise<void> {
    const updated = await this.run(m.id, () => this.api.changeStatus(m.id, 'PENDING'));
    if (updated) await this.afterChange(updated);
  }

  async complete(m: Maintenance): Promise<void> {
    const updated = await this.run(m.id, () => this.api.complete(m.id));
    if (!updated) return;
    await this.afterChange(updated);
    this.toast('ok', 'Intervention terminée', this.roomResult(updated));
    // la notification arrive quelques instants plus tard : on rafraîchit la fiche si elle est ouverte
    if (this.selected?.id === m.id) { await sleep(1500); void this.loadInbox(m); }
  }

  /** Autres demandes encore ouvertes sur la même chambre : tant qu'il y en a une, la chambre reste en maintenance. */
  otherOpen(m: Maintenance): Maintenance[] {
    return this.items.filter(x => x.id !== m.id && x.roomId === m.roomId && this.isOpen(x));
  }

  /** Ce que devient la chambre quand la demande est terminée ou annulée. */
  private roomResult(m: Maintenance): string {
    const room = this.roomLabel(m.roomId);
    const others = this.otherOpen(m);
    if (others.length) return `${room} reste en maintenance : ${this.openList(others)} encore ouverte${others.length > 1 ? 's' : ''}. Terminez aussi le reste pour la libérer.`;
    return m.roomSyncPending
      ? `${room} n’a pas pu être libérée : le service Hébergements ne répond pas. Changez son statut dans « Chambres ».`
      : `${room} est de nouveau disponible.`;
  }

  openList(list: Maintenance[]): string {
    return (list.length > 1 ? 'demandes ' : 'demande ') + list.map(x => '#' + x.id).join(', ');
  }

  async saveEdit(m: Maintenance): Promise<void> {
    const updated = await this.run(m.id, () => this.api.update(m.id, { ...this.editForm, title: this.editForm.title.trim() }));
    if (updated) { this.editing = false; this.toast('ok', 'Demande modifiée', `#${m.id}`); await this.afterChange(updated); }
  }

  async remove(m: Maintenance): Promise<void> {
    this.busy.add(m.id);
    try {
      await this.api.remove(m.id);
      this.toast('ok', 'Demande supprimée', `#${m.id}`);
      this.closeDetails();
      await this.refresh();
      void this.loadRooms();
    } catch (e) {
      this.toast('err', 'Action impossible', (e as ApiError).message, false);
    } finally {
      this.busy.delete(m.id);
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

  async openDetails(m: Maintenance): Promise<void> {
    this.assigning = null;
    this.selected = m;
    this.details = null;
    this.detailsError = null;
    this.editing = false;
    this.confirmDelete = false;
    this.technicianId = m.assignedTechnicianId ?? '';
    void this.loadInbox(m);
    try {
      const d = await this.api.details(m.id);
      if (this.selected?.id === m.id) this.details = d;
    } catch (e) {
      if (this.selected?.id === m.id) this.detailsError = e as ApiError;
    }
  }

  /** Comptes « Équipe technique » à qui confier une intervention. */
  async loadTechnicians(): Promise<void> {
    this.techniciansError = '';
    try {
      this.technicians = await this.api.technicians();
    } catch {
      this.techniciansError = 'Liste des techniciens indisponible : redémarrez user-service (8087).';
    }
  }

  /** Notifications de l'utilisateur connecté qui parlent de cette demande (« … #12 … »). */
  async loadInbox(m: Maintenance): Promise<void> {
    this.inboxError = '';
    try {
      const about = new RegExp(`#${m.id}(?!\\d)`);
      const all = await this.api.notifications(this.auth.userId);
      if (this.selected?.id !== m.id) return;
      this.inbox = all.filter(n => n.type === 'MAINTENANCE' && about.test(n.message ?? '')).sort((a, b) => b.id - a.id);
    } catch (e) {
      this.inbox = [];
      this.inboxError = (e as ApiError).message;
    }
  }

  /** Touche Échap : ferme la liste « Affecter » ou la fenêtre latérale ouverte. */
  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.assigning) this.assigning = null;
    else if (this.createOpen) this.createOpen = false; else this.closeDetails();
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
    switch (status) {
      case 'IN_PROGRESS': return this.start(m);
      case 'COMPLETED': return this.complete(m);
      case 'CANCELLED': return this.cancel(m);
      case 'PENDING': return this.reopen(m);
    }
  }

  /** Indice visuel pendant le glisser : colonne autorisée ou non. */
  dropHint(status: MaintenanceStatus): string {
    if (!this.dragged || this.dragged.status === status) return '';
    if (status === 'IN_PROGRESS' && !this.dragged.assignedTechnicianId) return 'drop-no';
    return canMoveTo(this.dragged.status, status) ? 'drop-ok' : 'drop-no';
  }

  /** Texte affiché dans la colonne survolée pendant le glisser. */
  dropMessage(status: MaintenanceStatus): string {
    if (this.dropHint(status) === 'drop-ok') return 'Déposer ici';
    if (status === 'IN_PROGRESS' && this.dragged?.status === 'PENDING') return 'Affectez d’abord un technicien';
    return 'Impossible : une demande avance toujours, sans retour en arrière';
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

  /** Demandes encore à traiter (en attente + en cours). */
  get openCount(): number { return this.count('PENDING') + this.count('IN_PROGRESS'); }

  get urgentOpen(): number {
    return this.items.filter(m => m.priority === 'HIGH' && (m.status === 'PENDING' || m.status === 'IN_PROGRESS')).length;
  }

  /** Demandes en attente qui n'ont pas encore de technicien. */
  get unassigned(): number {
    return this.items.filter(m => m.status === 'PENDING' && !m.assignedTechnicianId).length;
  }

  /** Les 5 demandes modifiées le plus récemment (bloc « Activité récente »). */
  get latest(): Maintenance[] {
    return [...this.items]
      .sort((a, b) => (b.updatedAt ?? b.reportDate).localeCompare(a.updatedAt ?? a.reportDate))
      .slice(0, 5);
  }

  /** Part des demandes réparées, pour l'anneau de l'en-tête. */
  get resolvedPct(): number {
    const total = this.stats?.total ?? 0;
    return total ? Math.round((this.count('COMPLETED') / total) * 100) : 0;
  }

  /** Longueur du trait de l'anneau (cercle de rayon 26 : périmètre ≈ 163,4). */
  get ringDash(): string {
    const full = 2 * Math.PI * 26;
    return `${(this.resolvedPct / 100) * full} ${full}`;
  }

  typeCount(type: MaintenanceType): number { return this.stats?.byType?.[type] ?? 0; }

  /** Clic sur une photo de type : ouvre le suivi filtré sur ce type. */
  showType(type: MaintenanceType): void {
    this.go('suivi');
    this.clearFilters();
    this.typeFilter = type;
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

  /** Libellé du statut d'une chambre. */
  roomStatus(status: string | undefined): string {
    switch (status) {
      case 'DISPONIBLE': return 'Disponible';
      case 'EN_MAINTENANCE': return 'En réparation';
      case 'OCCUPEE': return 'Occupée';
      default: return status ?? '—';
    }
  }

  /** Nom affiché à la place de l'identifiant du compte. */
  personName(id: string): string {
    if (id === this.auth.userId) return `${this.auth.username} (vous)`;
    return this.technicians.find(t => t.id === id)?.name ?? (/^\d+$/.test(id) ? `Compte n°${id}` : id);
  }

  techName(id: string | null | undefined): string {
    if (!id) return '';
    return this.personName(id);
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

  openCreate(): void {
    this.createOpen = true;
    this.formError = '';
    void this.loadRooms();
  }

  /** Message en bas de l'écran ; link = bouton « Voir le suivi » (affiché hors de la page Suivi). */
  toast(kind: Toast['kind'], title: string, text: string, link = true): void {
    const t = { id: this.toastId++, kind, title, text, link };
    this.toasts = [...this.toasts, t].slice(-4);
    setTimeout(() => this.toasts = this.toasts.filter(x => x.id !== t.id), kind === 'err' ? 7000 : Math.max(5000, text.length * 80));
  }

  trackById(_: number, m: { id: number }): number { return m.id; }

  private emptyForm(): MaintenanceForm {
    return { title: '', description: '', type: 'PLOMBERIE', priority: 'MEDIUM', roomId: null, reporterId: '' };
  }
}
