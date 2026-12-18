import { Injectable } from '@angular/core';
import Keycloak from 'keycloak-js';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private client = new Keycloak({
    url: 'http://localhost:8180',
    realm: 'stayeasy',
    clientId: 'stayeasy-frontend'
  });
  initialized = false;
  /**
   * Mode local (sans Docker) : Keycloak (port 8180) n'est pas lancé. L'appli s'ouvre quand même,
   * sans jeton ; la Gateway locale est lancée avec gateway.security.enabled=false.
   * Avec Docker, Keycloak répond et la connexion obligatoire fonctionne comme avant.
   */
  localMode = false;

  async init(): Promise<void> {
    if (this.initialized || this.localMode) return;
    if (!(await this.keycloakReachable())) { this.localMode = true; return; }
    await this.client.init({ onLoad: 'login-required', pkceMethod: 'S256', checkLoginIframe: false });
    this.initialized = true;
  }
  get token(): string | undefined { return this.client.token; }
  get username(): string { return this.localMode ? 'Invité' : this.client.tokenParsed?.['preferred_username'] ?? 'Utilisateur'; }
  get roles(): string[] { return this.client.tokenParsed?.['realm_access']?.['roles'] ?? []; }
  hasRole(role: string): boolean { return this.roles.includes(role); }
  async logout(): Promise<void> {
    if (this.localMode) { window.location.reload(); return; }
    await this.client.logout({ redirectUri: window.location.origin });
  }
  async refresh(): Promise<void> { if (this.initialized) await this.client.updateToken(30); }

  /** Keycloak répond-il ? (mode no-cors : on veut seulement savoir si le serveur est joignable) */
  private async keycloakReachable(): Promise<boolean> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 2000);
    try {
      await fetch('http://localhost:8180/realms/stayeasy', { mode: 'no-cors', signal: controller.signal });
      return true;
    } catch {
      return false;
    } finally {
      clearTimeout(timer);
    }
  }
}