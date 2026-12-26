import { Injectable } from '@angular/core';
import { API_BASE_URL } from './config';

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
  aud?: string;
  exp?: number;
  email?: string;
  preferred_username?: string;
  given_name?: string;
  family_name?: string;
  realm_access?: { roles?: string[] };
}

interface AuthResponse {
  accessToken: string;
  tokenType: 'Bearer';
  expiresIn: number;
}

const TOKEN_STORAGE_KEY = 'stayeasy.accessToken';
const AUTH_API = `${API_BASE_URL}/api/auth`;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly localPreviewRequested =
    ['localhost', '127.0.0.1'].includes(window.location.hostname) &&
    window.location.port === '4300' &&
    new URLSearchParams(window.location.search).get('auth') === 'off';
  private claims: TokenClaims | null = null;
  initialized = false;

  async init(): Promise<void> {
    if (this.initialized) return;
    this.initialized = true;
    if (this.localPreviewMode) return;

    const storedToken = sessionStorage.getItem(TOKEN_STORAGE_KEY);
    if (!storedToken) return;
    try {
      const claims = this.decodeClaims(storedToken);
      if (claims.iss !== 'stayeasy-user-service' || claims.aud !== 'stayeasy-api' ||
          typeof claims.exp !== 'number' || claims.exp <= Date.now() / 1000) {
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
  get username(): string { return this.localPreviewMode ? 'Démo locale' : this.claims?.preferred_username ?? this.email ?? 'Utilisateur'; }
  get roles(): string[] {
    return this.localPreviewMode
      ? ['VOYAGEUR_ETUDIANT']
      : this.claims?.realm_access?.roles ?? [];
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
    this.clearSession();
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
    if (claims.iss !== 'stayeasy-user-service' || claims.aud !== 'stayeasy-api' ||
        typeof claims.exp !== 'number' || claims.exp <= Date.now() / 1000) {
      throw new Error('Le service User a renvoyé un jeton invalide.');
    }

    sessionStorage.setItem(TOKEN_STORAGE_KEY, payload.accessToken);
    this.claims = claims;
    this.initialized = true;
  }

  private isTokenValid(): boolean {
    return typeof this.claims?.exp === 'number' && this.claims.exp > Date.now() / 1000;
  }

  private decodeClaims(token: string): TokenClaims {
    const parts = token.split('.');
    if (parts.length !== 3) throw new Error('Invalid JWT');
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=');
    return JSON.parse(atob(padded)) as TokenClaims;
  }

  private clearSession(): void {
    sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    this.claims = null;
  }
}
