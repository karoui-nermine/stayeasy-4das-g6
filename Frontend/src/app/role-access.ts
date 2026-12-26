export type AppSection =
  | 'dashboard'
  | 'hebergements'
  | 'chambres'
  | 'reservations'
  | 'factures'
  | 'jeu'
  | 'notifications'
  | 'colocation'
  | 'maintenance';

const SECTION_ROLES: Record<AppSection, readonly string[]> = {
  dashboard: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE'],
  hebergements: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE'],
  chambres: ['PROPRIETAIRE', 'EQUIPE_TECHNIQUE'],
  reservations: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE'],
  factures: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE'],
  jeu: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE'],
  notifications: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE'],
  colocation: ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE'],
  maintenance: ['PROPRIETAIRE', 'EQUIPE_TECHNIQUE']
};

export function canAccessSection(roles: readonly string[], section: AppSection): boolean {
  return roles.includes('ADMIN') || SECTION_ROLES[section].some(role => roles.includes(role));
}
