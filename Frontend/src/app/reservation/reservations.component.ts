import { CommonModule } from '@angular/common';
import { Component, OnInit, inject } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Reservation, ReservationService, ReservationStatus } from './reservation.service';

type ReservationFilter = 'ALL' | 'PENDING' | 'CONFIRMED';

@Component({
    selector: 'app-reservations',
    standalone: true,
    imports: [CommonModule, ReactiveFormsModule],
    templateUrl: './reservations.component.html',
    styleUrls: ['./reservations.component.scss']
})
export class ReservationsComponent implements OnInit {
    private fb = inject(FormBuilder);
    items: Reservation[] = [];
    editingId: number | null = null;
    showForm = false;
    saving = false;
    loading = true;
    error = '';
    success = '';
    activeFilter: ReservationFilter = 'ALL';

    form = this.fb.nonNullable.group({
        roomId: [null as number | null, [Validators.required, Validators.min(1)]],
        guestName: ['', Validators.required],
        guestId: ['', Validators.required],
        checkIn: ['', Validators.required],
        checkOut: ['', Validators.required],
    }, {
        validators: g => {
            const a = g.get('checkIn')?.value, d = g.get('checkOut')?.value;
            return a && d && d <= a ? { dates: true } : null;
        }
    });

    constructor(private api: ReservationService) {}

    ngOnInit() { this.load(); }

    get pendingCount() {
        return this.items.filter(r => r.status === 'PENDING').length;
    }

    get confirmedCount() {
        return this.items.filter(r => r.status === 'CONFIRMED').length;
    }

    get totalAmount() {
        return this.items.reduce((sum, r) => sum + (typeof r.totalAmount === 'number' ? r.totalAmount : 0), 0);
    }

    get filteredItems() {
        if (this.activeFilter === 'PENDING') return this.items.filter(r => r.status === 'PENDING');
        if (this.activeFilter === 'CONFIRMED') return this.items.filter(r => r.status === 'CONFIRMED');
        return this.items;
    }

    get stayNights() {
        const values = this.form.getRawValue();
        return this.countNights(values.checkIn, values.checkOut);
    }

    get nightlyRate(): number | null {
        const roomId = Number(this.form.controls.roomId.value);
        if (!roomId) return null;

        const previousReservation = this.items.reduce<Reservation | null>((latest, reservation) => {
            if (reservation.roomId !== roomId || typeof reservation.totalAmount !== 'number') return latest;
            if (!latest || reservation.checkIn > latest.checkIn) return reservation;
            return latest;
        }, null);

        if (!previousReservation) return null;
        const previousNights = this.countNights(previousReservation.checkIn, previousReservation.checkOut);
        return previousNights > 0
            ? previousReservation.totalAmount! / previousNights
            : null;
    }

    get estimatedTotal(): number | null {
        return this.nightlyRate === null || this.stayNights === 0
            ? null
            : this.nightlyRate * this.stayNights;
    }

    setFilter(filter: ReservationFilter) {
        this.activeFilter = filter;
    }

    roomImage(roomId: number) {
        return `assets/rooms/chambre-${roomId}.jpg`;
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
        this.loading = true;
        this.api.getAll().subscribe({
            next: r => {
                this.items = Array.isArray(r) ? r : [];
                this.error = '';
                this.loading = false;
            },
            error: e => {
                this.loading = false;
                this.fail(e, 'Impossible de charger les réservations. Vérifiez la Gateway et les microservices.');
            }
        });
    }

    invalid(name: string) {
        const c = this.form.get(name);
        return !!c && c.invalid && (c.touched || c.dirty);
    }

    label(s: ReservationStatus) {
        return { PENDING: 'En attente', CONFIRMED: 'Confirmée', CANCELLED: 'Annulée' }[s] ?? s;
    }

    openNew() {
        this.reset();
        this.showForm = true;
    }

    edit(r: Reservation) {
        this.editingId = r.id;
        this.form.enable();
        this.form.patchValue(r);
        ['roomId', 'guestName', 'guestId'].forEach(n => this.form.get(n)!.disable());
        this.showForm = true;
        window.scrollTo({ top: 0, behavior: 'smooth' });
    }

    save() {
        if (this.form.invalid) { this.form.markAllAsTouched(); return; }
        const v = this.form.getRawValue();
        const editing = this.editingId !== null;
        const req = editing
            ? this.api.update(this.editingId!, { checkIn: v.checkIn, checkOut: v.checkOut })
            : this.api.create({ roomId: v.roomId!, guestId: v.guestId, guestName: v.guestName, checkIn: v.checkIn, checkOut: v.checkOut });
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

    confirm(r: Reservation) {
        this.api.confirm(r.id).subscribe({
            next: () => { this.load(); this.notify('Réservation confirmée.'); },
            error: e => this.fail(e, 'La confirmation a échoué.')
        });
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

    private reset() {
        this.editingId = null;
        this.form.enable();
        this.form.reset({ roomId: null, guestName: '', guestId: '', checkIn: '', checkOut: '' });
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
