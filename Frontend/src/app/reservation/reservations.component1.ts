import { Component, OnInit } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Reservation, ReservationService, ReservationStatus } from './reservation.service';

@Component({
    selector: 'app-reservations',
    standalone: true,
    imports: [ReactiveFormsModule],
    template: `
    <h1>Réservations</h1>

    @if (error) { <div class="alert">{{ error }}</div> }

    <section class="card">
      <h2>{{ editingId ? 'Modifier les dates de la réservation #' + editingId : 'Nouvelle réservation' }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <label>N° de chambre
          <input type="number" min="1" formControlName="roomId" />
          @if (invalid('roomId')) { <small>Chambre obligatoire</small> }
        </label>
        <label>Nom du client
          <input formControlName="guestName" />
          @if (invalid('guestName')) { <small>Nom obligatoire</small> }
        </label>
        <label>Identifiant du client
          <input formControlName="guestId" />
          @if (invalid('guestId')) { <small>Identifiant obligatoire</small> }
        </label>
        <label>Arrivée
          <input type="date" formControlName="checkIn" />
          @if (invalid('checkIn')) { <small>Date obligatoire</small> }
        </label>
        <label>Départ
          <input type="date" formControlName="checkOut" />
          @if (invalid('checkOut')) { <small>Date obligatoire</small> }
        </label>
        @if (form.hasError('dates')) { <small class="full">Le départ doit être après l'arrivée</small> }
        <div class="actions full">
          <button type="submit" class="primary">{{ editingId ? 'Enregistrer' : 'Réserver' }}</button>
          @if (editingId) { <button type="button" (click)="reset()">Annuler la modification</button> }
        </div>
      </form>
    </section>

    <section class="card">
      <div class="head">
        <h2>Liste des réservations</h2>
        <button (click)="load()">Actualiser</button>
      </div>
      @if (items.length === 0) {
        <p class="empty">Aucune réservation. Ajoutez-en une avec le formulaire.</p>
      } @else {
        <div class="scroll">
          <table>
            <thead>
              <tr><th>#</th><th>Client</th><th>Chambre</th><th>Arrivée</th><th>Départ</th><th>Total</th><th>Statut</th><th></th></tr>
            </thead>
            <tbody>
              @for (r of items; track r.id) {
                <tr>
                  <td>{{ r.id }}</td>
                  <td>{{ r.guestName }}</td>
                  <td>{{ r.roomId }}</td>
                  <td>{{ r.checkIn }}</td>
                  <td>{{ r.checkOut }}</td>
                  <td>{{ r.totalAmount ?? '—' }}</td>
                  <td><span class="badge" [class]="r.status">{{ label(r.status) }}</span></td>
                  <td class="row-actions">
                    @if (r.status === 'PENDING') {
                      <button (click)="edit(r)">Modifier</button>
                      <button (click)="confirm(r)">Confirmer</button>
                    }
                    @if (r.status !== 'CANCELLED') {
                      <button (click)="cancel(r)">Annuler</button>
                    }
                    @if (r.status !== 'CONFIRMED') {
                      <button class="danger" (click)="remove(r)">Supprimer</button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </section>
  `,
    styles: [`
    :host { display: block; }
    h1 { color: #4a2570; margin: 0 0 16px; }
    h2 { color: #4a2570; font-size: 1.1rem; margin: 0 0 14px; }
    .head { display: flex; justify-content: space-between; align-items: center; }
    .card { background: #fff; border-radius: 18px; padding: 20px 24px; margin-bottom: 20px; box-shadow: 0 6px 24px rgba(74,37,112,.08); }
    form { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 14px; }
    label { display: flex; flex-direction: column; gap: 6px; font-size: .85rem; color: #5b4a6b; }
    input { padding: 9px 11px; border: 1px solid #d9cce6; border-radius: 10px; font: inherit; }
    input:disabled { background: #f4eff9; color: #8a7a99; }
    input:focus, button:focus-visible { outline: 2px solid #2a9d9d; outline-offset: 1px; }
    small { color: #b3263e; }
    .full { grid-column: 1 / -1; }
    .actions { display: flex; gap: 10px; }
    button { padding: 7px 14px; border-radius: 999px; border: 1px solid #c9b6dd; background: #fff; color: #4a2570; cursor: pointer; font: inherit; }
    button.primary { background: #5b2d8a; border-color: #5b2d8a; color: #fff; }
    button.danger { color: #b3263e; border-color: #f0c2ca; }
    .alert { background: #fdecef; color: #b3263e; padding: 10px 14px; border-radius: 10px; margin-bottom: 16px; }
    .empty { color: #7d6d8d; }
    .scroll { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; font-size: .92rem; }
    th, td { text-align: left; padding: 10px 8px; border-bottom: 1px solid #efe7f6; white-space: nowrap; }
    th { color: #7d6d8d; font-weight: 600; }
    .row-actions { display: flex; gap: 6px; }
    .badge { padding: 3px 10px; border-radius: 999px; font-size: .8rem; }
    .CONFIRMED { background: #dff4f1; color: #176b66; }
    .PENDING { background: #fff1d6; color: #8a5a00; }
    .CANCELLED { background: #fdecef; color: #b3263e; }
  `]
})
export class ReservationsComponent implements OnInit {
    items: Reservation[] = [];
    editingId: number | null = null;
    error = '';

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

    constructor(private fb: FormBuilder, private api: ReservationService) {}

    ngOnInit() { this.load(); }

    load() {
        this.api.getAll().subscribe({
            next: r => { this.items = r; this.error = ''; },
            error: e => this.fail(e, 'Impossible de charger les réservations. Vérifiez la Gateway.')
        });
    }

    invalid(name: string) {
        const c = this.form.get(name);
        return !!c && c.invalid && (c.touched || c.dirty);
    }

    label(s: ReservationStatus) {
        return { PENDING: 'En attente', CONFIRMED: 'Confirmée', CANCELLED: 'Annulée' }[s] ?? s;
    }

    save() {
        if (this.form.invalid) { this.form.markAllAsTouched(); return; }
        const v = this.form.getRawValue();
        const req = this.editingId
            ? this.api.update(this.editingId, { checkIn: v.checkIn, checkOut: v.checkOut })
            : this.api.create({ roomId: v.roomId!, guestId: v.guestId, guestName: v.guestName, checkIn: v.checkIn, checkOut: v.checkOut });
        req.subscribe({
            next: () => { this.reset(); this.load(); },
            error: e => this.fail(e, "L'enregistrement a échoué. Réessayez.")
        });
    }

    edit(r: Reservation) {
        this.editingId = r.id;
        this.form.patchValue(r);
        // Le backend ne modifie que les dates
        ['roomId', 'guestName', 'guestId'].forEach(n => this.form.get(n)!.disable());
        window.scrollTo({ top: 0, behavior: 'smooth' });
    }

    confirm(r: Reservation) {
        this.api.confirm(r.id).subscribe({
            next: () => this.load(),
            error: e => this.fail(e, 'La confirmation a échoué.')
        });
    }

    cancel(r: Reservation) {
        if (!confirm(`Annuler la réservation #${r.id} ?`)) return;
        this.api.cancel(r.id).subscribe({
            next: () => this.load(),
            error: e => this.fail(e, "L'annulation a échoué.")
        });
    }

    remove(r: Reservation) {
        if (!confirm(`Supprimer la réservation #${r.id} (${r.guestName}) ?`)) return;
        this.api.delete(r.id).subscribe({
            next: () => this.load(),
            error: e => this.fail(e, 'La suppression a échoué.')
        });
    }

    reset() {
        this.editingId = null;
        this.form.enable();
        this.form.reset({ roomId: null, guestName: '', guestId: '', checkIn: '', checkOut: '' });
    }

    // Affiche le message du backend (409, 400...) s'il existe
    private fail(e: any, fallback: string) {
        this.error = e?.error?.message || e?.error?.detail || (typeof e?.error === 'string' && e.error) || fallback;
    }
}