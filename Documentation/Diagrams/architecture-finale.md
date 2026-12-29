# Architecture finale et scénarios

Les microservices s'inscrivent dans Eureka. User parle aussi à Keycloak, et Facturation à Mollie (mode test).
Chaque diagramme existe aussi en image PNG dans ce dossier.

## Architecture finale

```mermaid
flowchart TB
  F["Front Angular :3000"]
  K["Keycloak :8180<br/>realm stayeasy"]
  G["API Gateway :9000<br/>jeton JWT, rôles, routes lb://"]
  E["Eureka :8761<br/>annuaire des services"]
  subgraph S["Microservices"]
    direction LR
    subgraph S1["Base PostgreSQL"]
      A["Hébergement :8088"]
      R["Réservation :8082"]
      I["Facturation :8085"]
      U["User partagé :8087<br/>Node.js"]
    end
    subgraph S2["Base MySQL"]
      M["Maintenance :8083"]
      C["Colocation :8084"]
      N["Notification :8086"]
    end
  end
  P[("PostgreSQL<br/>4 bases")]
  Q(["RabbitMQ<br/>échange stayeasy.events"])
  Y[("MySQL<br/>3 bases")]
  X["Prometheus :9090<br/>Grafana :3001"]
  F -->|"HTTP + jeton"| G
  F -.->|connexion| K
  G -.->|clés publiques| K
  G -.->|adresses| E
  G ==>|"lb://service"| S
  S1 --> P
  S1 <-->|événements| Q
  S2 <-->|événements| Q
  S2 --> Y
  X -.->|lit les mesures| S
```

## Appels synchrones (OpenFeign)

```mermaid
flowchart LR
  R[Réservation] -->|chambre, prix| A[Hébergement]
  R -->|facture payée ?| I[Facturation]
  A -->|réservations à venir ?| R
  I -->|réservation| R
  I -->|nom, e-mail| U[User]
  M[Maintenance] -->|chambre, statut| A
  C[Colocation] -->|hébergement, chambre| A
  C -->|réserver, annuler| R
  C -->|nom, préférences| U
  N[Notification] -->|e-mail, préférences| U
```

## Scénario 1 : réserver et payer

```mermaid
sequenceDiagram
  actor V as Voyageur
  participant G as Gateway
  participant R as Réservation
  participant A as Hébergement
  participant Q as RabbitMQ
  participant I as Facturation
  participant N as Notification
  participant U as User
  V->>G: POST /api/reservations + jeton
  G->>G: jeton valide, rôle autorisé
  G->>R: lb://reservation
  R->>A: OpenFeign : chambre, prix, propriétaire
  A-->>R: chambre disponible
  R-->>V: 201 En attente
  R-)Q: reservation.requested
  Q-)I: crée la facture
  I-)Q: invoice.created
  Q-)N: demande et facture
  N->>U: OpenFeign : e-mail du destinataire
  U-->>N: e-mail, préférences
  V->>G: payer la facture (Mollie, mode test)
  G->>I: lb://facturation
  I-)Q: invoice.paid
  Q-)R: réservation confirmée
  R-)Q: reservation.confirmed
  Q-)N: voyageur et propriétaire prévenus
```

## Scénario 2 : signaler une panne

```mermaid
sequenceDiagram
  actor P as Propriétaire
  participant G as Gateway
  participant M as Maintenance
  participant A as Hébergement
  participant Q as RabbitMQ
  participant N as Notification
  P->>G: POST /api/maintenances + jeton
  G->>M: lb://maintenance
  M->>A: OpenFeign : la chambre existe ?
  alt Hébergement arrêté
    M-->>P: 503 message clair
  else chambre trouvée
    M->>A: OpenFeign : statut en maintenance
    M-->>P: 201 créée
    M-)Q: maintenance.created
    Q-)N: propriétaire et technicien prévenus
  end
  Note over M,A: Fin de l'intervention : la chambre redevient disponible
  M-)Q: maintenance.completed
```

## Scénario 3 : réserver pour un groupe

```mermaid
sequenceDiagram
  actor O as Créateur du séjour
  participant C as Colocation
  participant R as Réservation
  participant Q as RabbitMQ
  participant I as Facturation
  participant N as Notification
  O->>C: réserver une chambre pour le groupe
  C->>R: OpenFeign : POST /api/reservations
  R-->>C: réservation en attente
  C-)Q: group-billing.requested
  Q-)I: facture partagée en parts égales
  I-)Q: group-billing.updated
  Q-)C: total et part de chacun
  C-)Q: colocation.reservation-requested
  Q-)N: créateur et participants prévenus
```

## Scénario 4 : 401 et 403

```mermaid
sequenceDiagram
  participant X as Client
  participant G as Gateway
  participant K as Keycloak
  participant S as Service
  X->>G: requête sans jeton
  G-->>X: 401
  X->>G: POST /api/auth/login
  G->>S: User demande le jeton à Keycloak
  S-->>X: jeton du voyageur
  X->>G: DELETE /api/accommodations/1 + jeton du voyageur
  G->>K: clés publiques du realm
  G-->>X: 403 rôle insuffisant
  X->>G: GET /api/notifications + jeton du voyageur
  G->>S: lb://notification-service
  S-->>X: 200 ses notifications seulement
```
