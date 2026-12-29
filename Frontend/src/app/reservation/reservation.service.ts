import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config';

export type ReservationStatus = 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED';

/** REJECTED : refus du propriétaire ; CANCELLED : annulation du voyageur ou paiement non reçu. */
export const RESERVATION_LABELS: Record<ReservationStatus, string> = {
    PENDING: 'En attente', CONFIRMED: 'Confirmée', REJECTED: 'Refusée', CANCELLED: 'Annulée'
};

export interface Reservation {
    id: number;
    roomId: number;
    guestId: string;
    guestName: string;
    checkIn: string;
    checkOut: string;
    totalAmount?: number;
    status: ReservationStatus;
    paymentId?: string | null;
    rejectionReason?: string | null;
}

/** Vérification d'une demande par le serveur ; problem est vide quand elle peut être acceptée. */
export interface ReservationAvailability {
    datesValid: boolean;
    roomAvailable: boolean;
    datesFree: boolean;
    problem: string | null;
}

export interface ReservationCreate {
    roomId: number;
    guestId: string;
    guestName: string;
    checkIn: string;
    checkOut: string;
}

@Injectable({ providedIn: 'root' })
export class ReservationService {
    private base = `${API_BASE_URL}/api/reservations`;

    constructor(private http: HttpClient) {}

    getAll(): Observable<Reservation[]> {
        return this.http.get<Reservation[]>(this.base);
    }
    getByUser(userId: string): Observable<Reservation[]> {
        return this.http.get<Reservation[]>(`${this.base}/user/${encodeURIComponent(userId)}`);
    }
    create(body: ReservationCreate): Observable<Reservation> {
        return this.http.post<Reservation>(this.base, body);
    }
    update(id: number, body: { checkIn: string; checkOut: string }): Observable<Reservation> {
        return this.http.put<Reservation>(`${this.base}/${id}`, body);
    }
    availability(id: number): Observable<ReservationAvailability> {
        return this.http.get<ReservationAvailability>(`${this.base}/${id}/availability`);
    }
    confirm(id: number): Observable<Reservation> {
        return this.http.patch<Reservation>(`${this.base}/${id}/confirm`, {});
    }
    /** Refus du propriétaire : la raison est obligatoire et envoyée au voyageur. */
    reject(id: number, reason: string): Observable<Reservation> {
        return this.http.patch<Reservation>(`${this.base}/${id}/reject`, { reason });
    }
    cancel(id: number): Observable<Reservation> {
        return this.http.patch<Reservation>(`${this.base}/${id}/cancel`, {});
    }
    delete(id: number): Observable<void> {
        return this.http.delete<void>(`${this.base}/${id}`);
    }
}