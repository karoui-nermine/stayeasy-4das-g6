import { Injectable } from '@angular/core';
import { API_BASE_URL, KEYCLOAK_ISSUER } from './config';

export interface RegisterRequest {
  nom: string;
  prenom: string;
  email: string;
  telephone: string;
  password: string;
  role?: 'VOYAGEUR_ETUDIANT' | 'PROPRIETAIRE' | 'EQUIPE_TECHNIQUE';
}

interface TokenClaims {
  sub?: string;
  iss?: string;
  aud?: string | string[];
  exp?: number;
  email?: string;
  preferred_username?: string;
  given_name?: string;
  family_name?: string;
  /** Rôles donnés dans Keycloak, client apiGateway. */
  resource_access?: Record<string, { roles?: string[] }>;
}

interface AuthResponse {
  accessToken: string;
  tokenType: 'Bearer';
  expiresIn: number;
  /** Présent après une connexion par la page de Keycloak : sert à la déconnexion. */
  idToken?: string;
}

const TOKEN_STORAGE_KEY = 'stayeasy.accessToken';
const ID_TOKEN_KEY = 'stayeasy.idToken';
const PKCE_KEY = 'stayeasy.pkce';
const OIDC = `${KEYCLOAK_ISSUER}/protocol/openid-connect`;
const AUTH_API = `${API_BASE_URL}/api/auth`;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly localPreviewRequested =
    ['localhost', '127.0.0.1'].includes(window.location.hostname) &&
    window.location.port === '4300' &&
    new URLSearchParams(window.location.search).get('auth') === 'off';
  private claims: TokenClaims | null = null;
  initialized = false;
  /** Raison d'un échec au retour de la page Keycloak, affichée dans la fenêtre de connexion. */
  keycloakError = '';

  async init(): Promise<void> {
    if (this.initialized) return;
    this.initialized = true;
    if (this.localPreviewMode) return;

    const params = new URLSearchParams(window.location.search);
    if (window.location.pathname === '/' && params.get('connexion') === 'keycloak') return this.openKeycloakLogin();
    if (window.location.pathname === '/' && params.has('state') && (params.has('code') || params.has('error'))) {
      return this.finishKeycloakLogin(params);
    }

    const storedToken = sessionStorage.getItem(TOKEN_STORAGE_KEY);
    if (!storedToken) return;
    try {
      const claims = this.decodeClaims(storedToken);
      if (!this.isKeycloakToken(claims)) {
        this.clearSession();
        return;
      }
      this.claims = claims;
    } catch {
      this.clearSession();
    }
  }

  get localPreviewMode(): boolean {
    return this.localPreviewRequested && !sessionStorage.getItem(TOKEN_STORAGE_KEY);
  }
  get authenticated(): boolean { return this.localPreviewMode || this.isTokenValid(); }
  get token(): string | undefined { return this.authenticated && !this.localPreviewMode ? sessionStorage.getItem(TOKEN_STORAGE_KEY) ?? undefined : undefined; }
  get subject(): string | undefined { return this.claims?.sub; }
  get userId(): string { return this.claims?.sub ?? ''; }
  get email(): string | undefined { return this.claims?.email; }
  get givenName(): string | undefined { return this.claims?.given_name; }
  get familyName(): string | undefined { return this.claims?.family_name; }
  /** Nom affiché : « Prénom Nom », sinon le début de l'e-mail (jamais l'adresse complète). */
  get username(): string {
    if (this.localPreviewMode) return 'Démo locale';
    const fullName = [this.givenName, this.familyName].map(part => part?.trim()).filter(Boolean).join(' ');
    return fullName || (this.claims?.preferred_username ?? this.email ?? '').split('@')[0] || 'Utilisateur';
  }
  get roles(): string[] {
    return this.localPreviewMode
      ? ['VOYAGEUR_ETUDIANT']
      : this.claims?.resource_access?.['apiGateway']?.roles ?? [];
  }

  hasRole(role: string): boolean { return this.roles.includes(role); }

  get roleLabel(): string {
    if (this.hasRole('ADMIN')) return 'Administrateur';
    if (this.hasRole('PROPRIETAIRE')) return 'Propriétaire';
    if (this.hasRole('EQUIPE_TECHNIQUE')) return 'Équipe technique';
    if (this.hasRole('VOYAGEUR_ETUDIANT')) return 'Voyageur / Étudiant';
    return 'Utilisateur';
  }

  async login(email: string, password: string): Promise<void> {
    await this.authenticate('/login', { email, password });
  }

  async register(request: RegisterRequest): Promise<void> {
    await this.authenticate('/register', request);
  }

  async logout(): Promise<void> {
    const idToken = sessionStorage.getItem(ID_TOKEN_KEY);
    this.clearSession();
    if (!idToken) return;
    // Ferme aussi la session de Keycloak : sinon la page 8180 reconnecterait le même compte sans rien demander.
    window.location.assign(`${OIDC}/logout?${new URLSearchParams({
      id_token_hint: idToken, post_logout_redirect_uri: `${window.location.origin}/`,
    })}`);
  }

  /** Standard flow du cours : le navigateur part sur la page de connexion de Keycloak (8180), avec PKCE. */
  private async openKeycloakLogin(): Promise<void> {
    const random = () => this.base64Url(crypto.getRandomValues(new Uint8Array(32)));
    const pkce = { state: random(), verifier: random() };
    sessionStorage.setItem(PKCE_KEY, JSON.stringify(pkce));
    const challenge = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(pkce.verifier));
    window.location.replace(`${OIDC}/auth?${new URLSearchParams({
      client_id: 'apiGateway', response_type: 'code', scope: 'openid', redirect_uri: `${window.location.origin}/`,
      state: pkce.state, code_challenge: this.base64Url(new Uint8Array(challenge)), code_challenge_method: 'S256',
    })}`);
    return new Promise(() => { /* la page est remplacée par celle de Keycloak */ });
  }

  /** Retour de Keycloak : /?code=… est échangé contre un jeton par user-service. */
  private async finishKeycloakLogin(params: URLSearchParams): Promise<void> {
    const pkce = JSON.parse(sessionStorage.getItem(PKCE_KEY) ?? 'null') as { state: string; verifier: string } | null;
    sessionStorage.removeItem(PKCE_KEY);
    window.history.replaceState(null, '', '/');
    this.clearSession();
    try {
      const code = params.get('code');
      if (!code || !pkce || pkce.state !== params.get('state')) throw new Error('Connexion Keycloak interrompue. Recommencez.');
      await this.authenticate('/keycloak', { code, redirectUri: `${window.location.origin}/`, codeVerifier: pkce.verifier });
    } catch (error) {
      const message = error instanceof Error ? error.message : '';
      this.keycloakError = message === 'AUTH_TIMEOUT' || message === 'AUTH_UNAVAILABLE'
        ? 'Service indisponible : vérifiez la Gateway (9000) et user-service (8087).' : message;
    }
  }

  private base64Url(bytes: Uint8Array): string {
    return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  }

  async refresh(): Promise<void> {
    if (this.localPreviewMode) return;
    if (this.claims && !this.isTokenValid()) {
      this.clearSession();
      throw new Error('Votre session a expiré. Reconnectez-vous.');
    }
  }

  private async authenticate(path: string, body: unknown): Promise<void> {
    let response: Response;
    const controller = new AbortController();
    const timeout = window.setTimeout(() => controller.abort(), 10000);
    try {
      response = await fetch(`${AUTH_API}${path}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        signal: controller.signal,
      });
    } catch {
      if (controller.signal.aborted) {
        throw new Error('AUTH_TIMEOUT');
      }
      throw new Error('AUTH_UNAVAILABLE');
    } finally {
      window.clearTimeout(timeout);
    }

    const payload = await response.json() as Partial<AuthResponse> & { error?: string };
    if (!response.ok) throw new Error(payload.error || 'Échec de l’authentification.');
    if (typeof payload.accessToken !== 'string' || payload.tokenType !== 'Bearer') {
      throw new Error('Réponse d’authentification invalide.');
    }

    const claims = this.decodeClaims(payload.accessToken);
    if (!this.isKeycloakToken(claims)) {
      throw new Error('Le jeton reçu ne vient pas de Keycloak. Redémarrez user-service (8087).');
    }

    sessionStorage.setItem(TOKEN_STORAGE_KEY, payload.accessToken);
    if (payload.idToken) sessionStorage.setItem(ID_TOKEN_KEY, payload.idToken);
    else sessionStorage.removeItem(ID_TOKEN_KEY);
    this.claims = claims;
    this.initialized = true;
  }

  /** Jeton signé par Keycloak pour StayEasy et encore valable (la signature est vérifiée par la Gateway). */
  private isKeycloakToken(claims: TokenClaims): boolean {
    return claims.iss === KEYCLOAK_ISSUER && [claims.aud].flat().includes('stayeasy-api')
      && typeof claims.exp === 'number' && claims.exp > Date.now() / 1000;
  }

  private isTokenValid(): boolean {
    return typeof this.claims?.exp === 'number' && this.claims.exp > Date.now() / 1000;
  }

  private decodeClaims(token: string): TokenClaims {
    const parts = token.split('.');
    if (parts.length !== 3) throw new Error('Invalid JWT');
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=');
    // UTF-8 : sans cela, les accents des noms (« Inès ») seraient mal affichés
    const bytes = Uint8Array.from(atob(padded), char => char.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes)) as TokenClaims;
  }

  private clearSession(): void {
    sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    sessionStorage.removeItem(ID_TOKEN_KEY);
    this.claims = null;
  }
}
