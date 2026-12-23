import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config';

export type ReservationStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED';

export interface Reservation {
    id: number;
    roomId: number;
    guestId: string;
    guestName: string;
    checkIn: string;
    checkOut: string;
    totalAmount?: number;
    status: ReservationStatus;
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
    confirm(id: number): Observable<Reservation> {
        return this.http.patch<Reservation>(`${this.base}/${id}/confirm`, {});
    }
    cancel(id: number): Observable<Reservation> {
        return this.http.patch<Reservation>(`${this.base}/${id}/cancel`, {});
    }
    delete(id: number): Observable<void> {
        return this.http.delete<void>(`${this.base}/${id}`);
    }
}