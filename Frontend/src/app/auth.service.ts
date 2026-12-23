import { Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class AuthService {
  initialized = true;

  async init(): Promise<void> {
    this.initialized = true;
  }
  get token(): string | undefined { return undefined; }
  get username(): string { return 'Mode demonstration'; }
  get roles(): string[] { return ['PROPRIETAIRE']; }
  hasRole(role: string): boolean { return this.roles.includes(role); }
  async logout(): Promise<void> { window.location.reload(); }
  async refresh(): Promise<void> {}
}