export const API_BASE_URL = 'http://localhost:9000';

/** Keycloak : realm « stayeasy » (émetteur des jetons). */
export const KEYCLOAK_ISSUER = 'http://localhost:8180/realms/stayeasy';

export const SERVICE_PORTS = {
  accommodation: 8088,
  reservation: 8082,
  maintenance: 8083,
  colocation: 8084,
  facturation: 8085,
  notification: 8086,
} as const;
