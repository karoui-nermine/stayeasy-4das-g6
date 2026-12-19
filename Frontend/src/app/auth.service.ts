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

  async init(): Promise<void> {
    if (this.initialized) return;
    // check-sso : le visiteur non connecté voit la page d'accueil publique au lieu d'être redirigé vers Keycloak.
    await this.client.init({ onLoad: 'check-sso', pkceMethod: 'S256', checkLoginIframe: false });
    this.initialized = true;
  }
  get authenticated(): boolean { return !!this.client.authenticated; }
  async login(): Promise<void> { await this.client.login({ redirectUri: window.location.origin + '/' }); }
  async register(): Promise<void> { await this.client.register({ redirectUri: window.location.origin + '/' }); }
  get token(): string | undefined { return this.client.token; }
  get username(): string { return this.client.tokenParsed?.['preferred_username'] ?? 'Utilisateur'; }
  get roles(): string[] { return this.client.tokenParsed?.['realm_access']?.['roles'] ?? []; }
  hasRole(role: string): boolean { return this.roles.includes(role); }
  /** Libellé du rôle métier StayEasy de l'utilisateur connecté. */
  get roleLabel(): string {
    if (this.hasRole('PROPRIETAIRE')) return 'Propriétaire';
    if (this.hasRole('EQUIPE_TECHNIQUE')) return 'Équipe technique';
    if (this.hasRole('VOYAGEUR_ETUDIANT')) return 'Voyageur / Étudiant';
    return 'Utilisateur';
  }
  async logout(): Promise<void> { await this.client.logout({ redirectUri: window.location.origin }); }
  async refresh(): Promise<void> { if (this.initialized && this.client.authenticated) await this.client.updateToken(30); }
}