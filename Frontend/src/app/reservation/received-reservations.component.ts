import { CommonModule } from '@angular/common';
import { Component, ElementRef, EventEmitter, Input, Output, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { Accommodation, Room } from '../accommodation.service';
import { destinationPhotoUrl } from '../destination-photo';
import { nightsBetween } from '../stay-stats.component';
import { RESERVATION_LABELS, Reservation, ReservationAvailability, ReservationService } from './reservation.service';

type Decision = 'confirm' | 'reject';

/** Demandes reçues par le propriétaire : il vérifie les dates et la chambre, puis accepte, ou refuse avec une raison envoyée au voyageur. */
@Component({
    selector: 'app-received-reservations',
    standalone: true,
    imports: [CommonModule, FormsModule],
    templateUrl: './received-reservations.component.html',
    styleUrls: ['./received-reservations.component.scss']
})
export class ReceivedReservationsComponent {
    @Input({ required: true }) items: Reservation[] = [];
    @Input() rooms: Room[] = [];
    @Input() accommodations: Accommodation[] = [];
    /** Décision enregistrée : message à afficher par la page, qui recharge la liste. */
    @Output() decided = new EventEmitter<string>();
    /** La demande a changé entre-temps (payée, annulée…) : la page recharge la liste. */
    @Output() outdated = new EventEmitter<void>();
    @ViewChild('dialog') private dialog!: ElementRef<HTMLDialogElement>;

    readonly labels = RESERVATION_LABELS;
    readonly reasons = ['Chambre en travaux', 'Logement fermé à ces dates', 'Durée de séjour non acceptée'];
    selected: Reservation | null = null;
    decision: Decision = 'confirm';
    reason = '';
    busy = false;
    error = '';
    availability: ReservationAvailability | null = null;
    checking = false;
    private check?: Subscription;
    /** La demande n'est plus dans l'état affiché : on recharge quand la fenêtre se ferme, après lecture du message. */
    stale = false;

    constructor(private api: ReservationService) {}

    room(r: Reservation): Room | undefined {
        return this.rooms.find(room => room.id === r.roomId);
    }

    home(r: Reservation): Accommodation | undefined {
        const room = this.room(r);
        return this.accommodations.find(home => home.id === room?.accommodationId);
    }

    homeName(r: Reservation): string {
        return this.home(r)?.name ?? (this.rooms.length ? 'Hébergement supprimé' : 'Hébergement non chargé');
    }

    roomName(r: Reservation): string {
        const room = this.room(r);
        return room ? `Chambre ${room.number} · ${room.type}` : `Chambre n° ${r.roomId}`;
    }

    photo(r: Reservation): string {
        return destinationPhotoUrl(this.home(r)?.city, 500);
    }

    nights(r: Reservation): number {
        return nightsBetween(r.checkIn, r.checkOut);
    }

    day(date: string): Date {
        return new Date(`${date}T00:00:00`);
    }

    paymentLabel(r: Reservation): string {
        if (r.status !== 'PENDING' && r.status !== 'CONFIRMED') return '';
        return r.paymentId ? 'Payée' : 'Paiement attendu';
    }

    ask(r: Reservation, decision: Decision): void {
        this.selected = r;
        this.decision = decision;
        this.reason = '';
        this.error = '';
        this.stale = false;
        this.dialog.nativeElement.showModal();
        this.verify();
    }

    /** Demande au serveur si les dates et la chambre permettent d'accepter. */
    verify(): void {
        if (!this.selected) return;
        this.check?.unsubscribe();
        this.availability = null;
        this.checking = true;
        this.error = '';
        this.check = this.api.availability(this.selected.id).subscribe({
            next: result => { this.availability = result; this.checking = false; },
            error: e => {
                this.checking = false;
                this.error = e?.error?.message || 'La disponibilité n’a pas pu être vérifiée. Réessayez.';
            }
        });
    }

    get checks(): { ok: boolean; label: string }[] {
        const a = this.availability;
        return a ? [
            { ok: a.datesValid, label: a.datesValid ? 'Dates valides' : 'Date d’arrivée déjà passée' },
            { ok: a.roomAvailable, label: a.roomAvailable ? 'Chambre disponible' : 'Chambre non disponible' },
            { ok: a.datesFree, label: a.datesFree ? 'Aucune autre réservation à ces dates' : 'Dates déjà prises par une autre réservation' }
        ] : [];
    }

    /** Raisons proposées : d'abord celle que la vérification a trouvée. */
    get suggestions(): string[] {
        const found = this.checks.find(c => !c.ok)?.label;
        return found ? [found, ...this.reasons] : this.reasons;
    }

    refuseInstead(): void {
        this.decision = 'reject';
        this.reason = this.suggestions[0];
        this.error = '';
    }

    close(event?: Event): void {
        event?.preventDefault();
        if (!this.busy) this.dialog.nativeElement.close();
    }

    closed(): void {
        this.check?.unsubscribe();
        if (this.stale) this.outdated.emit();
    }

    send(): void {
        const r = this.selected;
        const reason = this.reason.trim();
        if (!r || this.busy || (this.decision === 'confirm' && (!this.availability || this.availability.problem))) return;
        if (this.decision === 'reject' && !reason) {
            this.error = 'Indiquez la raison du refus : le voyageur la recevra.';
            return;
        }
        this.busy = true;
        this.error = '';
        const request = this.decision === 'confirm' ? this.api.confirm(r.id) : this.api.reject(r.id, reason);
        request.subscribe({
            next: () => {
                this.busy = false;
                this.close();
                this.decided.emit(this.decision === 'confirm'
                    ? `Demande #${r.id} acceptée. ${r.guestName} est prévenu(e).`
                    : `Demande #${r.id} refusée. ${r.guestName} reçoit votre raison.`);
            },
            error: e => {
                this.busy = false;
                this.error = e?.error?.message || 'La décision n’a pas été enregistrée. Réessayez.';
                if (e?.status === 403 || e?.status === 404 || e?.status === 409) this.stale = true;
            }
        });
    }
}
