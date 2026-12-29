import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, OnChanges, OnDestroy, OnInit, Output, SimpleChanges, inject } from '@angular/core';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin, Subscription } from 'rxjs';
import { Accommodation, AccommodationService, Room } from '../accommodation.service';
import { AuthService } from '../auth.service';
import { destinationPhotoUrl } from '../destination-photo';
import { StayStats, StayStatsComponent, average, byMonth, nightsBetween, rank } from '../stay-stats.component';
import { ReceivedReservationsComponent } from './received-reservations.component';
import { RESERVATION_LABELS, Reservation, ReservationService, ReservationStatus } from './reservation.service';

type ReservationFilter = 'ALL' | ReservationStatus;
/** Date du jour au format AAAA-MM-JJ, à l'heure de l'utilisateur. */
const today = () => new Date().toLocaleDateString('sv-SE');
type ReservationSort = 'arrival-asc' | 'arrival-desc' | 'amount-desc' | 'amount-asc' | 'client-asc';

@Component({
    selector: 'app-reservations',
    standalone: true,
    imports: [CommonModule, FormsModule, ReactiveFormsModule, StayStatsComponent, ReceivedReservationsComponent],
    templateUrl: './reservations.component.html',
    styleUrls: ['./reservations.component.scss']
})
export class ReservationsComponent implements OnInit, OnChanges, OnDestroy {
    @Input() refreshTrigger = 0;
    @Input() searchQuery = '';
    @Output() loginRequested = new EventEmitter<void>();

    private fb = inject(FormBuilder);
    items: Reservation[] = [];
    accommodations: Accommodation[] = [];
    allRooms: Room[] = [];
    rooms: Room[] = [];
    editingId: number | null = null;
    showForm = false;
    saving = false;
    loading = true;
    loadFailed = false;
    private loadRequest?: Subscription;
    readonly filters: { value: ReservationFilter; label: string }[] = [
        { value: 'ALL', label: 'Toutes' }, { value: 'PENDING', label: 'En attente' }, { value: 'CONFIRMED', label: 'Confirmées' },
        { value: 'REJECTED', label: 'Refusées' }, { value: 'CANCELLED', label: 'Annulées' }
    ];
    loadingRooms = true;
    error = '';
    roomError = '';
    success = '';
    activeFilter: ReservationFilter = 'ALL';
    searchTerm = '';
    sortBy: ReservationSort = 'arrival-asc';
    readonly today = today();
    readonly heroCities = ['Hammamet', 'Tozeur', 'Tabarka', 'Tunis', 'Aïn Draham'];
    heroSlide = 0;
    private heroTimer?: number;

    form = this.fb.nonNullable.group({
        roomId: [null as number | null, [Validators.required, Validators.min(1)]],
        guestName: ['', Validators.required],
        checkIn: ['', Validators.required],
        checkOut: ['', Validators.required],
    }, {
        validators: g => {
            const a = g.get('checkIn')?.value, d = g.get('checkOut')?.value;
            if (a && a < today()) return { past: true };
            return a && d && d <= a ? { dates: true } : null;
        }
    });

    constructor(
        private api: ReservationService,
        private accommodationApi: AccommodationService,
        private auth: AuthService
    ) {}

    ngOnInit() {
        this.load();
        this.loadRoomOptions();
        if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            this.heroTimer = window.setInterval(() => {
                this.heroSlide = (this.heroSlide + 1) % this.heroCities.length;
            }, 5200);
        }
    }

    ngOnChanges(changes: SimpleChanges) {
        if (changes['searchQuery']) this.searchTerm = this.searchQuery;
        if (changes['refreshTrigger'] && !changes['refreshTrigger'].firstChange) {
            this.load();
            this.loadRoomOptions();
        }
    }

    ngOnDestroy(): void {
        this.loadRequest?.unsubscribe();
        if (this.heroTimer !== undefined) window.clearInterval(this.heroTimer);
    }

    get isOwner() {
        return this.auth.hasRole('PROPRIETAIRE');
    }

    /** Le propriétaire ne réserve pas : il répond aux demandes reçues pour ses logements. */
    get received(): boolean {
        return this.isOwner;
    }

    /** Demandes que le propriétaire doit encore confirmer ou refuser. */
    pendingReceived = 0;

    count(filter: ReservationFilter): number {
        return filter === 'ALL' ? this.items.length : this.items.filter(r => r.status === filter).length;
    }

    /** Explique une liste vide : sans chambre disponible, aucun voyageur ne peut réserver. */
    get noRequestHint(): string {
        const homes = this.accommodations.filter(home => home.ownerId === this.auth.subject);
        const rooms = this.allRooms.filter(room => homes.some(home => home.id === room.accommodationId));
        if (this.roomError || rooms.some(room => room.status === 'DISPONIBLE')) return 'Les réservations faites pour vos chambres apparaîtront ici.';
        if (!rooms.length) return 'Vous n’avez pas encore de chambre. Ajoutez-en une dans « Chambres » pour recevoir des demandes.';
        const list = rooms.map(room => `chambre ${room.number} : ${this.roomStatusLabel(room).toLowerCase()}`).join(', ');
        return `Les voyageurs ne peuvent pas réserver, car aucune de vos chambres n’est disponible (${list}). Changez le statut dans « Chambres ».`;
    }

    private statsKey: unknown[] = [];
    private statsCache!: StayStats;
    /** Recalculées seulement quand les réservations ou les hébergements changent ; les refusées et annulées ne comptent pas dans les séjours. */
    get stats(): StayStats {
        const key = [this.items, this.allRooms];
        if (key.some((value, i) => value !== this.statsKey[i])) {
            this.statsKey = key;
            const count = (status: ReservationStatus) => this.count(status);
            const kept = this.items.filter(r => r.status === 'PENDING' || r.status === 'CONFIRMED');
            const nights = kept.map(r => nightsBetween(r.checkIn, r.checkOut));
            const paid = this.items.filter(r => r.status === 'CONFIRMED').reduce((sum, r) => sum + Number(r.totalAmount ?? 0), 0);
            this.statsCache = {
                figures: [
                    { label: 'Réservations', value: this.items.length, hint: `${count('PENDING')} ${this.received ? 'à traiter' : 'en attente'}` },
                    { label: 'Nuits réservées', value: nights.reduce((a, b) => a + b, 0), hint: `${average(nights).toLocaleString('fr-FR')} nuits par séjour en moyenne` },
                    { label: 'Taux de confirmation', value: this.items.length ? Math.round(count('CONFIRMED') / this.items.length * 100) : 0, unit: '%', hint: `${count('CONFIRMED')} sur ${this.items.length}` },
                    { label: 'Montant confirmé', value: Math.round(paid), unit: 'DT', hint: 'Réservations confirmées uniquement' }
                ],
                parts: [
                    { label: 'Confirmées', value: count('CONFIRMED'), color: '#0a9c9e' },
                    { label: 'En attente', value: count('PENDING'), color: '#d9851a' },
                    { label: 'Refusées', value: count('REJECTED'), color: '#7a4bb0' },
                    { label: 'Annulées', value: count('CANCELLED'), color: '#d64f6f' }
                ],
                months: byMonth(kept.map(r => r.checkIn)),
                ranking: rank(kept.map(r => this.stayName(r.roomId)), i => nights[i])
            };
        }
        return this.statsCache;
    }

    private stayName(roomId: number): string {
        const room = this.allRooms.find(item => item.id === roomId);
        return this.accommodations.find(item => item.id === room?.accommodationId)?.name ?? `Chambre ${roomId}`;
    }

    get filteredItems() {
        const query = this.normalize(this.searchTerm);
        const results = this.items.filter(reservation => {
            const matchesStatus = this.activeFilter === 'ALL' || reservation.status === this.activeFilter;
            if (!matchesStatus) return false;
            if (!query) return true;
            const searchable = [
                reservation.id,
                reservation.guestName,
                this.label(reservation.status),
                reservation.checkIn,
                reservation.checkOut,
                this.roomDescription(reservation.roomId),
                this.reservationCity(reservation.roomId)
            ].join(' ');
            return this.normalize(searchable).includes(query);
        });

        return results.sort((a, b) => {
            switch (this.sortBy) {
                case 'arrival-desc': return b.checkIn.localeCompare(a.checkIn);
                case 'amount-desc': return Number(b.totalAmount ?? 0) - Number(a.totalAmount ?? 0);
                case 'amount-asc': return Number(a.totalAmount ?? 0) - Number(b.totalAmount ?? 0);
                case 'client-asc': return a.guestName.localeCompare(b.guestName, 'fr', { sensitivity: 'base' });
                default: return a.checkIn.localeCompare(b.checkIn);
            }
        });
    }

    get stayNights() {
        const values = this.form.getRawValue();
        return this.countNights(values.checkIn, values.checkOut);
    }

    get nightlyRate(): number | null {
        const roomId = Number(this.form.controls.roomId.value);
        if (!roomId) return null;
        return this.rooms.find(room => room.id === roomId)?.price ?? null;
    }

    get estimatedTotal(): number | null {
        return this.nightlyRate === null || this.stayNights === 0
            ? null
            : this.nightlyRate * this.stayNights;
    }

    get clientId(): string {
        return this.auth.subject ?? '';
    }

    get selectedAccommodation(): Accommodation | undefined {
        const roomId = Number(this.form.controls.roomId.value);
        const room = this.allRooms.find(item => item.id === roomId);
        return this.accommodations.find(item => item.id === room?.accommodationId);
    }

    get storyPhoto(): string {
        return destinationPhotoUrl(this.selectedAccommodation?.city ?? 'Hammamet', 1200);
    }

    setFilter(filter: ReservationFilter) {
        this.activeFilter = filter;
    }

    setHeroSlide(index: number): void {
        this.heroSlide = index;
    }

    heroPhoto(city: string): string {
        return destinationPhotoUrl(city, 1600);
    }

    roomImage(roomId: number) {
        const room = this.allRooms.find(item => item.id === roomId);
        const accommodation = this.accommodations.find(item => item.id === room?.accommodationId);
        return destinationPhotoUrl(accommodation?.city, 900);
    }

    reservationCity(roomId: number): string {
        const room = this.allRooms.find(item => item.id === roomId);
        return this.accommodations.find(item => item.id === room?.accommodationId)?.city || 'Tunisie';
    }

    roomLabel(room: Room) {
        const accommodation = this.accommodations.find(item => item.id === room.accommodationId);
        const name = accommodation?.name ?? `Hébergement #${room.accommodationId}`;
        return `${name} · Chambre ${room.number} · ${room.type} · ${room.price} DT/nuit`;
    }

    roomDescription(roomId: number) {
        const room = this.allRooms.find(item => item.id === roomId);
        if (!room) return `Chambre ${roomId}`;
        const accommodation = this.accommodations.find(item => item.id === room.accommodationId);
        return `${accommodation?.name ?? 'Hébergement'} · ${accommodation?.city ?? 'Tunisie'} · Chambre ${room.number}`;
    }

    onRoomImageError(event: Event) {
        const image = event.target;
        if (!(image instanceof HTMLImageElement)) return;
        if (image.src.endsWith('/room-placeholder.svg')) {
            image.hidden = true;
            return;
        }
        image.src = 'assets/images/room-placeholder.svg';
    }

    load() {
        this.loadRequest?.unsubscribe();
        this.loading = true;
        this.loadFailed = false;
        const userId = this.auth.subject;
        if (!userId) {
            this.loading = false;
            this.loadFailed = true;
            this.error = 'Connectez-vous pour charger vos réservations.';
            this.loginRequested.emit();
            return;
        }
        const received = this.received;
        this.loadRequest = (received ? this.api.getAll() : this.api.getByUser(userId)).subscribe({
            next: r => {
                this.items = Array.isArray(r) ? r : [];
                if (received) this.pendingReceived = this.count('PENDING');
                this.error = '';
                this.loading = false;
            },
            error: e => {
                this.loading = false;
                this.loadFailed = true;
                this.items = [];
                if (e?.status === 401) this.loginRequested.emit();
                this.fail(e, 'Impossible de charger les réservations. Vérifiez la Gateway et les microservices.');
            }
        });
    }

    loadRoomOptions() {
        this.loadingRooms = true;
        this.roomError = '';
        forkJoin({
            accommodations: this.accommodationApi.getAccommodations(),
            rooms: this.accommodationApi.getRooms()
        }).subscribe({
            next: result => {
                this.accommodations = result.accommodations;
                this.allRooms = result.rooms;
                this.rooms = this.allRooms.filter(room => room.status === 'DISPONIBLE');
                this.loadingRooms = false;
            },
            error: e => {
                this.loadingRooms = false;
                this.roomError = e?.status === 401
                    ? 'Connectez-vous pour charger les hébergements et leurs chambres.'
                    : 'Impossible de charger les chambres. Vérifiez le service Accommodation.';
                if (e?.status === 401) this.loginRequested.emit();
            }
        });
    }

    /** Chambres existantes mais non réservables : affichées grisées avec leur statut. */
    get unavailableRooms(): Room[] {
        return this.allRooms.filter(room => !this.rooms.some(r => r.id === room.id));
    }

    get roomsHint(): string {
        if (this.loadingRooms || this.roomError || this.rooms.length) return '';
        return this.allRooms.length
            ? 'Aucune chambre disponible pour le moment. Le propriétaire peut changer leur statut dans « Chambres ».'
            : 'Aucune chambre enregistrée. Un propriétaire doit d’abord en ajouter une dans « Chambres ».';
    }

    roomStatusLabel(room: Room): string {
        const labels: Record<string, string> = {
            OCCUPEE: 'Occupée', EN_MAINTENANCE: 'En maintenance', HORS_SERVICE: 'Hors service', PARTAGEE: 'Partagée'
        };
        return labels[room.status] ?? room.status;
    }

    invalid(name: string) {
        const c = this.form.get(name);
        return !!c && c.invalid && (c.touched || c.dirty);
    }

    label(s: ReservationStatus) {
        return RESERVATION_LABELS[s] ?? s;
    }

    openNew() {
        this.reset();
        if (!this.auth.subject) {
            this.error = 'Connectez-vous à votre compte pour réserver un séjour.';
            this.loginRequested.emit();
            return;
        }
        this.form.patchValue({
            guestName: [this.auth.givenName, this.auth.familyName].filter(Boolean).join(' ')
        });
        this.showForm = true;
    }

    edit(r: Reservation) {
        this.editingId = r.id;
        this.form.enable();
        this.form.patchValue({
            roomId: r.roomId,
            guestName: r.guestName,
            checkIn: r.checkIn,
            checkOut: r.checkOut
        });
        ['roomId', 'guestName'].forEach(n => this.form.get(n)!.disable());
        this.showForm = true;
        window.scrollTo({ top: 0, behavior: 'smooth' });
    }

    save() {
        if (this.form.invalid) { this.form.markAllAsTouched(); return; }
        const v = this.form.getRawValue();
        const editing = this.editingId !== null;
        if (!editing && !this.auth.subject) {
            this.error = 'Connectez-vous à votre compte pour réserver un séjour.';
            this.loginRequested.emit();
            return;
        }
        const req = editing
            ? this.api.update(this.editingId!, { checkIn: v.checkIn, checkOut: v.checkOut })
            : this.api.create({
                roomId: v.roomId!,
                guestId: this.auth.subject!,
                guestName: v.guestName,
                checkIn: v.checkIn,
                checkOut: v.checkOut
            });
        this.saving = true;
        req.subscribe({
            next: () => {
                this.saving = false;
                this.close();
                this.load();
                this.notify(editing ? 'Dates modifiées.' : 'Réservation créée.');
            },
            error: e => { this.saving = false; this.fail(e, "L'enregistrement a échoué. Réessayez."); }
        });
    }

    onDecided(message: string): void {
        this.load();
        this.notify(message);
    }

    cancel(r: Reservation) {
        if (!window.confirm(`Annuler la réservation #${r.id} ?`)) return;
        this.api.cancel(r.id).subscribe({
            next: () => { this.load(); this.notify('Réservation annulée.'); },
            error: e => this.fail(e, "L'annulation a échoué.")
        });
    }

    remove(r: Reservation) {
        if (!window.confirm(`Supprimer la réservation #${r.id} (${r.guestName}) ?`)) return;
        this.api.delete(r.id).subscribe({
            next: () => { this.load(); this.notify('Réservation supprimée.'); },
            error: e => this.fail(e, 'La suppression a échoué.')
        });
    }

    close() {
        this.reset();
        this.showForm = false;
    }

    private countNights(checkIn: string, checkOut: string) {
        if (!checkIn || !checkOut) return 0;
        const arrival = Date.parse(`${checkIn}T00:00:00Z`);
        const departure = Date.parse(`${checkOut}T00:00:00Z`);
        return Number.isFinite(arrival) && Number.isFinite(departure) && departure > arrival
            ? Math.round((departure - arrival) / 86_400_000)
            : 0;
    }

    private normalize(value: string): string {
        return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();
    }

    private reset() {
        this.editingId = null;
        this.form.enable();
        this.form.reset({ roomId: null, guestName: '', checkIn: '', checkOut: '' });
    }

    private notify(msg: string) {
        this.error = '';
        this.success = msg;
        setTimeout(() => this.success = '', 3500);
    }

    private fail(e: any, fallback: string) {
        this.success = '';
        this.error = e?.error?.message || e?.error?.detail || (typeof e?.error === 'string' && e.error) || fallback;
    }
}
