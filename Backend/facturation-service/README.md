# StayEasy — Microservice `facturation-service`

## 1. Rôle du microservice

`facturation-service` gère la facturation des séjours et réservations sur la plateforme **StayEasy** :
- Création, consultation, modification et suppression manuelles de factures (`invoice`) et de lignes de facture (`invoice_line`).
- Calcul automatique du montant total (`total_amount`) égal à la somme des totaux de lignes (`line_total = quantity * unit_price`).
- Garantie d'unicité : **une seule facture par réservation** (`reservation_id` unique) et numéro de facture unique généré automatiquement (`FAC-YYYY-...`).
- Gestion contrôlée du cycle de vie des factures : `ISSUED` → `PAID` ou `ISSUED` → `CANCELLED` (avec `payment_ref` lors du paiement).
- Intégration synchrone via **OpenFeign + Eureka** (`ReservationClient`) pour générer une facture depuis une réservation.
- Intégration asynchrone via **RabbitMQ** (`reservation.confirmed` → création sans doublon → publication `invoice.created`).

---

## 2. Ports et services utilisés

| Composant | Rôle | Nom Eureka | Port |
|---|---|---|---|
| **Eureka Server** | Registre de services | — | `8761` |
| **API Gateway** | Point d'entrée HTTP (`/api/invoices/**` → `lb://facturation-service`) | `API-GATEWAY` | `9000` |
| **facturation-service** | Microservice Facturation (PostgreSQL `facturation_db`) | `FACTURATION-SERVICE` | `8085` |
| **reservation-stub** | Stub simulé de Reservation (réservations fictives en mémoire) | `RESERVATION-SERVICE` | `8082` |
| **PostgreSQL** | Base de données `facturation_db` | — | `5432` |
| **RabbitMQ** | Broker AMQP (`5672`) & interface Web (`15672`, `guest`/`guest`) | — | `5672` / `15672` |

URLs utiles :
- Gateway : `http://localhost:9000/api/invoices`
- Swagger UI (`facturation-service`) : `http://localhost:8085/swagger-ui/index.html`
- Swagger UI (`reservation-stub`) : `http://localhost:8082/swagger-ui/index.html`
- Eureka Dashboard : `http://localhost:8761`
- RabbitMQ Management : `http://localhost:15672`

---

## 3. Schéma des 2 tables (`facturation_db`)

Relation **1 facture → plusieurs lignes** (`1:N`) avec suppression en cascade (`ON DELETE CASCADE`) :

```mermaid
erDiagram
    INVOICE ||--o{ INVOICE_LINE : "contient (cascade)"
    INVOICE {
        bigint id PK
        varchar invoice_number UK "NOT NULL, généré"
        bigint reservation_id UK "Nullable pour factures manuelles"
        varchar user_id
        varchar owner_id
        varchar customer_name
        numeric total_amount "NOT NULL (= somme des line_total)"
        varchar currency "NOT NULL, défaut TND"
        varchar payment_url
        varchar payment_ref "Référence de paiement"
        varchar status "ISSUED | PAID | CANCELLED"
        timestamp expires_at
        timestamp paid_at
        timestamp created_at
    }
    INVOICE_LINE {
        bigint id PK
        bigint invoice_id FK "NOT NULL, ON DELETE CASCADE"
        varchar description "NOT NULL"
        integer quantity "NOT NULL (>= 1)"
        numeric unit_price "NOT NULL (> 0)"
        numeric line_total "NOT NULL (= quantity * unit_price)"
    }
```

### Règles métier appliquées
- **Total calculé** : `invoice.total_amount` est recalculé automatiquement à chaque ajout, modification ou suppression d'une ligne (`SUM(invoice_line.line_total)`).
- **Unicité par réservation** : `reservation_id` est unique en base et vérifié en service (`409 Conflict` si une facture existe déjà).
- **Transitions de statut contrôlées** :
  - `ISSUED` → `PAID` (renseigne `paid_at` et `payment_ref`)
  - `ISSUED` → `CANCELLED`
  - Toute modification de lignes ou nouvelle transition sur une facture `PAID` ou `CANCELLED` renvoie `409 Conflict`.

---

## 4. Ordre de lancement

### Option A — Lancement via Docker Compose (recommandé)
Depuis le dossier `stayeasy/` (avec le profil `stub` pour lancer `reservation-stub` sur `8082` à la place du service Reservation complet) :

```powershell
# 1. Démarrer l'infrastructure de données (PostgreSQL et RabbitMQ)
docker compose up -d postgres rabbitmq

# 2. Démarrer Eureka
docker compose up -d --build eureka

# 3. Démarrer la Gateway (9000), reservation-stub (8082) et facturation-service (8085)
docker compose --profile stub up -d --build api-gateway reservation-stub facturation-service
```

### Option B — Lancement en local (Maven, Java 17)
1. **Infrastructure** : démarrer PostgreSQL (`5432`, base `facturation_db`, user/pass `stayeasy`) et RabbitMQ (`5672` / `15672`).
2. **Eureka Server** (`8761`) :
   ```powershell
   cd stayeasy/infra/eureka-server
   mvn spring-boot:run
   ```
3. **API Gateway** (`9000`) :
   ```powershell
   cd stayeasy/infra/api-gateway
   mvn spring-boot:run
   ```
4. **Reservation Stub** (`8082`) :
   ```powershell
   cd stayeasy/backend/reservation-stub
   mvn spring-boot:run
   ```
5. **Facturation Service** (`8085`) :
   ```powershell
   cd stayeasy/backend/facturation-service
   mvn spring-boot:run
   ```

Vérifier ensuite dans Eureka (`http://localhost:8761`) que `API-GATEWAY`, `FACTURATION-SERVICE` et `RESERVATION-SERVICE` sont bien enregistrés (`UP`).

---

## 5. Endpoints et exemples (`curl`)

Tous les endpoints sont accessibles directement sur `http://localhost:8085` **ou** via l'API Gateway sur `http://localhost:9000`.

### 5.1 CRUD Factures (`/api/invoices`)

- **Lister les factures** (filtres optionnels `?userId=...&ownerId=...&status=ISSUED`) :
```bash
curl http://localhost:9000/api/invoices
```

- **Créer une facture manuellement avec ses lignes** :
```bash
curl -X POST http://localhost:9000/api/invoices \
  -H "Content-Type: application/json" \
  -d '{
    "userId": "voyageur-10",
    "ownerId": "proprio-1",
    "customerName": "Lina Kazdaghli",
    "currency": "TND",
    "lines": [
      { "description": "Nuitées Studio Tunis", "quantity": 3, "unitPrice": 120.00 },
      { "description": "Frais de ménage", "quantity": 1, "unitPrice": 35.00 }
    ]
  }'
```
*(Total calculé automatiquement : `395.00`)*

- **Consulter une facture par ID / par réservation** :
```bash
curl http://localhost:9000/api/invoices/1
curl http://localhost:9000/api/invoices/reservation/1
```

- **Modifier une facture (`ISSUED` uniquement)** :
```bash
curl -X PUT http://localhost:9000/api/invoices/1 \
  -H "Content-Type: application/json" \
  -d '{
    "customerName": "Lina K.",
    "currency": "TND"
  }'
```

- **Supprimer une facture (cascade sur `invoice_line`)** :
```bash
curl -X DELETE http://localhost:9000/api/invoices/1
```

### 5.2 CRUD Lignes de facture (`/api/invoices/{id}/lines`)

- **Lister / Ajouter / Modifier / Supprimer une ligne** :
```bash
curl http://localhost:9000/api/invoices/1/lines

curl -X POST http://localhost:9000/api/invoices/1/lines \
  -H "Content-Type: application/json" \
  -d '{ "description": "Option petit-déjeuner", "quantity": 2, "unitPrice": 15.00 }'

curl -X PUT http://localhost:9000/api/invoices/1/lines/2 \
  -H "Content-Type: application/json" \
  -d '{ "description": "Option petit-déjeuner", "quantity": 3, "unitPrice": 15.00 }'

curl -X DELETE http://localhost:9000/api/invoices/1/lines/2
```

### 5.3 Transitions de statut

- **Payer une facture (`ISSUED` → `PAID`)** :
```bash
curl -X POST http://localhost:9000/api/invoices/1/pay \
  -H "Content-Type: application/json" \
  -d '{ "paymentRef": "FLOUCI-2026-001" }'
```
*(Ou via `PATCH /api/invoices/1/status` avec `{"status": "PAID", "paymentRef": "..."}` ; `POST /api/invoices/1/verify` est également conservé comme alias.)*

- **Annuler une facture (`ISSUED` → `CANCELLED`)** :
```bash
curl -X PATCH http://localhost:9000/api/invoices/1/cancel
```

### 5.4 Codes d'erreur gérés
- `400 Bad Request` : champs manquants ou invalides (`quantity < 1`, `unitPrice <= 0`, JSON invalide, `endDate <= startDate`).
- `404 Not Found` : facture, ligne ou réservation (OpenFeign) introuvable.
- `409 Conflict` : facture déjà existante pour `reservationId`, transition de statut interdite (`PAID` → `CANCELLED`, etc.), modification d'une facture non `ISSUED`.
- `503 Service Unavailable` : `reservation-service` (`reservation-stub`) ou RabbitMQ indisponible.

---

## 6. Explication des 2 scénarios

### Scénario 1 — Synchrone via OpenFeign (`POST /api/invoices/from-reservation/{reservationId}`)

```mermaid
sequenceDiagram
    participant Client
    participant Gateway as API Gateway (9000)
    participant Fact as facturation-service (8085)
    participant Eureka as Eureka (8761)
    participant Stub as reservation-stub (8082)

    Client->>Gateway: POST /api/invoices/from-reservation/1
    Gateway->>Fact: Forward (lb://facturation-service)
    Fact->>Eureka: Résout "reservation-service"
    Fact->>Stub: Feign GET /api/reservations/1
    Stub-->>Fact: 200 JSON (id, roomId, roomLabel, userId, guestName, ownerId, checkIn, checkOut, nights, nightlyPrice, totalAmount, currency)
    Fact->>Fact: Crée Invoice (ISSUED) + InvoiceLine(s) dans PostgreSQL
    Fact-->>Gateway: 201 Created (InvoiceResponse + lines)
```

- **Qui appelle qui** : `facturation-service` appelle `reservation-service` (`reservation-stub`) via l'interface Feign `ReservationClient` résolue par Eureka.
- **Champs lus depuis Reservation** : `id`, `roomId`, `roomLabel`, `userId` / `guestId`, `guestName`, `ownerId`, `checkIn`, `checkOut`, `nights`, `nightlyPrice`, `totalAmount`, `currency`, `expiresAt`.
- **Gestion d'erreurs** :
  - `404` si la réservation n'existe pas dans le stub.
  - `409` si une facture existe déjà pour ce `reservationId`.
  - `503` si `reservation-stub` est arrêté ou absent d'Eureka.

### Scénario 2 — Asynchrone via RabbitMQ (`reservation.confirmed` → `invoice.created`)

```mermaid
sequenceDiagram
    participant Producer as Reservation / Test Endpoint / RabbitMQ UI
    participant Ex as Exchange "stayeasy.events" (topic)
    participant Q as Queue "facturation.queue"
    participant Listener as ReservationListener (facturation-service)
    participant DB as PostgreSQL (facturation_db)

    Producer->>Ex: Publish routingKey="reservation.confirmed"
    Ex->>Q: Route message JSON
    Q->>Listener: Consomme le message
    Listener->>DB: Vérifie existence par reservationId (sans doublon)
    Listener->>DB: Insère Invoice (ISSUED) + InvoiceLine(s)
    Listener->>Ex: Publie routingKey="invoice.created"
```

- **Champs consommés sur `reservation.confirmed`** :
  - `reservationId` (Long)
  - `userId` (String)
  - `totalPrice` (BigDecimal)
  - `roomId` (Long)
  - `startDate` (LocalDate `YYYY-MM-DD`)
  - `endDate` (LocalDate `YYYY-MM-DD`)
- **Champs publiés sur `invoice.created`** :
  - `invoiceId`, `invoiceNumber`, `reservationId`, `userId`, `totalAmount`, `currency`, `status`, `linesCount`.
- **Idempotence** : si le même `reservationId` arrive deux fois, aucune deuxième facture n'est créée (vérification préalable + contrainte unique `reservation_id`).

---

## 7. Comment tester avec le stub et sans le vrai `Reservation`

### Tester le Scénario 1 (OpenFeign + `reservation-stub`)
Le stub pré-charge les réservations fictives **ID `1` à `5`** (`GET http://localhost:8082/api/reservations`) :

1. **Cas nominal (`201 Created`)** :
   ```bash
   curl -X POST http://localhost:9000/api/invoices/from-reservation/1
   ```
2. **Doublon (`409 Conflict`)** : relancer la même commande pour l'ID `1`.
3. **Réservation inexistante (`404 Not Found`)** :
   ```bash
   curl -X POST http://localhost:9000/api/invoices/from-reservation/999
   ```
4. **Service indisponible (`503 Service Unavailable`)** : arrêter `reservation-stub` (ex. `docker compose stop reservation-stub`), puis appeler :
   ```bash
   curl -X POST http://localhost:9000/api/invoices/from-reservation/2
   ```

### Tester le Scénario 2 (RabbitMQ sans le vrai service Reservation)

**Méthode 1 — Via l'endpoint de test de `facturation-service`** (publie un vrai message dans RabbitMQ) :
```bash
curl -X POST http://localhost:9000/api/invoices/test/simulate-reservation-confirmed \
  -H "Content-Type: application/json" \
  -d '{
    "reservationId": 200,
    "userId": "voyageur-20",
    "totalPrice": 420.00,
    "roomId": 108,
    "startDate": "2026-12-20",
    "endDate": "2026-12-23"
  }'
```
Vérifier ensuite la création de la facture :
```bash
curl http://localhost:9000/api/invoices/reservation/200
```
*(Si vous renvoyez exactement la même requête avec `reservationId: 200`, aucun doublon ne sera créé.)*

**Méthode 2 — Depuis l'interface RabbitMQ (`http://localhost:15672`)** :
1. Se connecter (`guest` / `guest`).
2. Aller dans **Exchanges** → **`stayeasy.events`** → **Publish message**.
3. Renseigner **Routing key** = `reservation.confirmed`.
4. Renseigner **Properties** : `content_type` = `application/json`.
5. Coller le **Payload** :
   ```json
   {
     "reservationId": 201,
     "userId": "voyageur-21",
     "totalPrice": 300.00,
     "roomId": 105,
     "startDate": "2027-01-10",
     "endDate": "2027-01-13"
   }
   ```
6. Cliquer sur **Publish message**, puis vérifier avec `curl http://localhost:9000/api/invoices/reservation/201`.

---

## 8. Limites

- **Simulation du microservice `Reservation`** : pour préserver l'indépendance du module et éviter de modifier le microservice `reservation-service` principal, les appels synchrones OpenFeign (`Scénario 1`) s'appuient sur le stub `reservation-stub` (données en mémoire non persistées, réinitialisées au redémarrage), et les événements `reservation.confirmed` (`Scénario 2`) sont testés via l'endpoint de simulation ou l'interface RabbitMQ.
- **Paiement simulé** : les endpoints `/pay` et `/verify` simulent la confirmation de paiement sans appel réel à un prestataire externe (Flouci / Stripe).
- **Sécurité Gateway sur `/api/invoices/**`** : la route `/api/invoices/**` est ouverte (`permitAll`) dans `SecurityConfig` de l'API Gateway afin de permettre les tests directs sur `http://localhost:9000/api/invoices` sans jeton Keycloak.
