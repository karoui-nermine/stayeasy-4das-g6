import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from './config';

export interface Accommodation {
  id?: number;
  name: string;
  description?: string | null;
  address?: string | null;
  city?: string | null;
  type?: string | null;
  maxCapacity?: number | null;
  pricePerNight?: number | null;
  ownerId?: string | null;
  status?: string | null;
}

export type AccommodationWrite = Omit<Accommodation, 'id'>;

export interface Room {
  id: number;
  number: string;
  type: string;
  capacity: number;
  price: number;
  status: string;
  accommodationId: number;
}

export interface RoomWrite {
  number: string;
  type: string;
  capacity: number;
  price: number;
  status: string;
  accommodationId: number;
}

@Injectable({ providedIn: 'root' })
export class AccommodationService {
  private readonly base = `${API_BASE_URL}/api`;

  constructor(private http: HttpClient) {}

  getAccommodations(): Observable<Accommodation[]> {
    return this.http.get<Accommodation[]>(`${this.base}/accommodations`);
  }

  getRooms(): Observable<Room[]> {
    return this.http.get<Room[]>(`${this.base}/rooms`);
  }

  createAccommodation(accommodation: AccommodationWrite): Observable<Accommodation> {
    return this.http.post<Accommodation>(`${this.base}/accommodations`, accommodation);
  }

  updateAccommodation(id: number, accommodation: AccommodationWrite): Observable<Accommodation> {
    return this.http.put<Accommodation>(`${this.base}/accommodations/${id}`, accommodation);
  }

  deleteAccommodation(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/accommodations/${id}`);
  }

  createRoom(room: RoomWrite): Observable<Room> {
    return this.http.post<Room>(`${this.base}/rooms`, room);
  }

  updateRoom(id: number, room: RoomWrite): Observable<Room> {
    return this.http.put<Room>(`${this.base}/rooms/${id}`, room);
  }

  deleteRoom(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/rooms/${id}`);
  }
}
