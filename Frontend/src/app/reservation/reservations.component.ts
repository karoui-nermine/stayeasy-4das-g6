import { Component, OnInit } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Reservation, ReservationService, ReservationStatus } from './reservation.service';

@Component({
    selector: 'app-reservations',
    standalone: true,
    imports: [ReactiveFormsModule],
    template: `
<header class="page-head">
  <div>
    <p class="eyebrow">Plateforme de séjours &amp; bien-être</p>
    <h1>Réservations</h1>
  </div>
  <button type="button" class="btn btn-teal" (click)="openNew()">Nouvelle réservation</button>
</header>

@if (error) { <div class="notice notice-error" role="alert">{{ error }}</div> }
@if (success) { <div class="notice notice-ok" role="status">{{ success }}</div> }

@if (showForm) {
  <section class="card">
    <div class="card-head">
      <div>
        <h2>{{ editingId ? 'Modifier la réservation #' + editingId : 'Nouvelle réservation' }}</h2>
        <p class="sub">
          {{ editingId ? 'Seules les dates peuvent être modifiées, tant que la réservation est en attente.' : 'Renseignez le séjour. Le montant est calculé automatiquement.' }}
        </p>
      </div>
    </div>

    <form [formGroup]="form" (ngSubmit)="save()" class="form-grid">
      <div class="field">
        <label for="roomId">N° de chambre</label>
        <input id="roomId" type="number" min="1" formControlName="roomId" [class.invalid]="invalid('roomId')" />
        @if (invalid('roomId')) { <span class="err">Indiquez un numéro de chambre</span> }
      </div>

      <div class="field">
        <label for="guestName">Nom du client</label>
        <input id="guestName" formControlName="guestName" [class.invalid]="invalid('guestName')" />
        @if (invalid('guestName')) { <span class="err">Indiquez le nom du client</span> }
      </div>

      <div class="field">
        <label for="guestId">Identifiant du client</label>
        <input id="guestId" formControlName="guestId" [class.invalid]="invalid('guestId')" />
        @if (invalid('guestId')) { <span class="err">Indiquez l'identifiant</span> }
      </div>

      <div class="field">
        <label for="checkIn">Arrivée</label>
        <input id="checkIn" type="date" formControlName="checkIn" [class.invalid]="invalid('checkIn')" />
        @if (invalid('checkIn')) { <span class="err">Choisissez la date d'arrivée</span> }
      </div>

      <div class="field">
        <label for="checkOut">Départ</label>
        <input id="checkOut" type="date" formControlName="checkOut" [class.invalid]="invalid('checkOut')" />
        @if (invalid('checkOut')) { <span class="err">Choisissez la date de départ</span> }
      </div>

      @if (form.hasError('dates')) {
        <p class="err full">Le départ doit être après l'arrivée.</p>
      }

      <div class="form-actions full">
        <button type="submit" class="btn btn-primary" [disabled]="saving">
          {{ saving ? 'Enregistrement...' : (editingId ? 'Enregistrer les dates' : 'Créer la réservation') }}
        </button>
        <button type="button" class="btn btn-ghost" (click)="close()">Annuler</button>
      </div>
    </form>
  </section>
}

<section class="card">
  <div class="card-head">
    <div>
      <h2>Réservations</h2>
      <p class="sub">Consultez et gérez les séjours enregistrés.</p>
    </div>
    <button type="button" class="btn btn-primary" (click)="load()">Actualiser</button>
  </div>

  @if (items.length === 0) {
    <div class="empty">Aucune réservation pour le moment. Créez la première avec « Nouvelle réservation ».</div>
  } @else {
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>N°</th><th>Client</th><th>Chambre</th><th>Arrivée</th><th>Départ</th><th>Total</th><th>Statut</th><th></th>
          </tr>
        </thead>
        <tbody>
          @for (r of items; track r.id) {
            <tr>
              <td>#{{ r.id }}</td>
              <td class="strong">{{ r.guestName }}</td>
              <td>{{ r.roomId }}</td>
              <td>{{ r.checkIn }}</td>
              <td>{{ r.checkOut }}</td>
              <td>{{ r.totalAmount ?? '—' }}</td>
              <td><span [class]="'badge ' + r.status">{{ label(r.status) }}</span></td>
              <td>
                <div class="row-actions">
                  @if (r.status === 'PENDING') {
                    <button type="button" class="btn btn-sm" (click)="edit(r)">Modifier</button>
                    <button type="button" class="btn btn-sm btn-teal-outline" (click)="confirm(r)">Confirmer</button>
                  }
                  @if (r.status !== 'CANCELLED') {
                    <button type="button" class="btn btn-sm" (click)="cancel(r)">Annuler</button>
                  }
                  @if (r.status !== 'CONFIRMED') {
                    <button type="button" class="btn btn-sm btn-danger" (click)="remove(r)">Supprimer</button>
                  }
                </div>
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
:host {
  display: block;
  --purple-dark: #4a2268;
  --purple-light: #9b59b6;
  --teal: #2aa6a6;
  --teal-dark: #1f8a8a;
  --text: #3b2a4a;
  --muted: #7a6a88;
  --border: #e6d9f0;
  --bg-soft: #f1e6f7;
  --red: #c0392b;
  --yellow: #b7791f;
}
.page-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; margin-bottom: 24px; }
.eyebrow { margin: 0 0 6px; font-size: 11px; font-weight: 700; letter-spacing: .14em; text-transform: uppercase; color: var(--purple-light); }
.page-head h1 { margin: 0; font-size: 34px; font-weight: 800; color: var(--purple-dark); }
.card { background: #fff; border-radius: 24px; padding: 24px; margin-bottom: 24px; box-shadow: 0 10px 30px rgba(74,34,104,.08); }
.card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 18px; }
.card h2 { margin: 0 0 4px; font-size: 20px; font-weight: 700; color: var(--purple-dark); }
.sub { margin: 0; font-size: 14px; color: var(--muted); }
.btn { border: 1px solid var(--border); background: #fff; color: var(--purple-dark); font: inherit; font-size: 14px; font-weight: 700; padding: 10px 20px; border-radius: 999px; cursor: pointer; transition: transform .15s, box-shadow .15s, opacity .15s; }
.btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 6px 14px rgba(74,34,104,.15); }
.btn:disabled { opacity: .6; cursor: not-allowed; }
.btn-primary { border: none; color: #fff; background: linear-gradient(135deg, var(--purple-dark), var(--purple-light)); }
.btn-teal { border: none; color: #fff; background: var(--teal); }
.btn-teal:hover:not(:disabled) { background: var(--teal-dark); }
.btn-ghost { background: transparent; color: var(--muted); }
.btn-sm { padding: 6px 14px; font-size: 12px; }
.btn-teal-outline { color: var(--teal-dark); border-color: var(--teal); }
.btn-danger { color: var(--red); border-color: #f1c3be; }
.notice { padding: 12px 18px; border-radius: 14px; margin-bottom: 20px; font-size: 14px; font-weight: 600; }
.notice-error { background: #fdecea; color: var(--red); }
.notice-ok { background: #e3f6f5; color: var(--teal-dark); }
.form-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 18px; }
.full { grid-column: 1 / -1; }
.field { display: flex; flex-direction: column; gap: 6px; }
.field label { font-size: 13px; font-weight: 700; color: var(--purple-dark); }
.field input { font: inherit; font-size: 14px; padding: 11px 14px; border: 1.5px solid var(--border); border-radius: 14px; background: #fff; color: var(--text); outline: none; transition: border-color .15s, box-shadow .15s; }
.field input:focus { border-color: var(--teal); box-shadow: 0 0 0 3px rgba(42,166,166,.18); }
.field input.invalid { border-color: var(--red); }
.err { margin: 0; font-size: 12px; color: var(--red); }
.form-actions { display: flex; gap: 12px; flex-wrap: wrap; }
.empty { padding: 36px 20px; text-align: center; color: var(--muted); background: var(--bg-soft); border: 1px dashed var(--purple-light); border-radius: 16px; }
.table-wrap { overflow-x: auto; }
table { width: 100%; border-collapse: collapse; font-size: 14px; }
th { text-align: left; padding: 10px 12px; font-size: 12px; text-transform: uppercase; letter-spacing: .06em; color: var(--muted); border-bottom: 2px solid var(--border); }
td { padding: 12px; color: var(--text); border-bottom: 1px solid #f1e9f6; vertical-align: middle; }
td.strong { font-weight: 700; color: var(--purple-dark); }
tr:hover td { background: #faf6fd; }
.row-actions { display: flex; gap: 6px; flex-wrap: wrap; justify-content: flex-end; }
.badge { display: inline-block; padding: 4px 12px; border-radius: 999px; font-size: 12px; font-weight: 700; }
.badge.PENDING { background: #fdf3d8; color: var(--yellow); }
.badge.CONFIRMED { background: #e3f6f5; color: var(--teal-dark); }
.badge.CANCELLED { background: #fdecea; color: var(--red); }
@media (max-width: 640px) {
  .page-head { flex-direction: column; align-items: flex-start; }
  .page-head h1 { font-size: 26px; }
  .card { padding: 18px; border-radius: 20px; }
  .card-head { flex-direction: column; }
}
`]
})
export class ReservationsComponent implements OnInit {
    items: Reservation[] = [];
    editingId: number | null = null;
    showForm = false;
    saving = false;
    error = '';
    success = '';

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
            next: r => { this.items = Array.isArray(r) ? r : []; this.error = ''; },
            error: e => this.fail(e, 'Impossible de charger les réservations. Vérifiez la Gateway et les microservices.')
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