# StayEasy — Microservice `facturation-service`

## Démarrage rapide pour un collègue

### 1. Récupérer la branche

`facturation` contient déjà `main`, `molka`, `isra-khlifi`, `colocation` et `reservation` (versions du 25/12/2026) :

```powershell
git status                      # enregistrer d'abord son travail (git add, git commit)
git fetch origin
git merge origin/facturation
```

- La branche `molka` du 28/12/2026 contient déjà `facturation` ; elle y ajoute la connexion par Keycloak, décrite dans ses propres guides (`infra/keycloak/README.md`).
- Utiliser `git fetch` avant : sans lui, Git fusionne une ancienne version de la branche.
- La branche `accomodation` n'est pas incluse et donne des conflits. Son code du service Hébergement est déjà présent, dans la version complétée par la branche `reservation`.
- En cas de conflit sur `Backend/facturation-service` ou `Frontend/src/app/invoices`, garder la version de `facturation` :
  ```powershell
  git checkout origin/facturation -- Backend/facturation-service Frontend/src/app/invoices
  ```
  Pour les autres fichiers en conflit, décider avec la personne qui les a écrits.

### 2. Configurer (facultatif)

Sans fichier `.env`, le projet démarre avec un paiement simulé et aucun e-mail. Pour changer un réglage : `Copy-Item .env.example .env`, puis remplir `.env`. Ne jamais l'enregistrer dans Git. La clé Mollie de test et le mot de passe d'application Gmail sont personnels : chacun crée les siens.

### 3. Lancer

```powershell
docker compose up -d --build
docker compose ps -a
```

- Site : http://localhost:3000. Créer deux comptes avec « Créer un compte » : un propriétaire et un voyageur.
- Santé du service : http://localhost:8085/actuator/health doit afficher `UP`.
- Le propriétaire crée un hébergement et une chambre, le voyageur réserve : la facture apparaît dans **Factures**.

### 4. Remettre à zéro la facturation

À faire seulement si une ancienne version du service a déjà tourné sur ce PC. **Les factures locales sont effacées.**

```powershell
docker compose stop facturation-service
docker compose exec postgres psql -U stayeasy -d postgres -c "DROP DATABASE IF EXISTS facturation_db WITH (FORCE)"
docker compose exec postgres psql -U stayeasy -d postgres -c "CREATE DATABASE facturation_db"
docker compose exec rabbitmq rabbitmqctl delete_queue facturation.queue
docker compose up -d facturation-service
```

### 5. Problèmes connus

| Message | Cause | Solution |
|---|---|---|
| `dependency failed to start: container …rabbitmq… exited (1)` | RabbitMQ s'arrête parfois à son premier démarrage (`.erlang.cookie: eacces`) | relancer `docker compose up -d` |
| `PRECONDITION_FAILED - inequivalent arg 'x-dead-letter-exchange'` | `facturation.queue` a été créée par l'ancienne version | supprimer la file (étape 4) |
| Erreur SQL au démarrage de facturation | tables d'une ancienne version | recréer la base (étape 4) |
| `503` par la Gateway juste après un démarrage | le service n'est pas encore connu d'Eureka | attendre une minute |
| `401` | jeton absent, ou `JWT_SECRET` différent entre User, Gateway et Facturation | se reconnecter ; laisser `JWT_SECRET` vide dans `.env` |
| Facture annulée toute seule | `PAYMENT_DELAY` dépassé (15 minutes par défaut) | augmenter `PAYMENT_DELAY` dans `.env` |
| `mvn test` se connecte à RabbitMQ | `InvoiceIntegrationTest` utilise `localhost:5672` | `mvn test "-Dtest=!InvoiceIntegrationTest"` |

---

## 1. Rôle du microservice

`facturation-service` gère la facturation des séjours et réservations sur la plateforme **StayEasy** :
- Création, consultation, modification et suppression manuelles de factures (`invoice`) et de lignes de facture (`invoice_line`).
- Calcul automatique du montant total (`total_amount`) égal à la somme des totaux de lignes (`line_total = quantity * unit_price`).
- Garantie d'unicité : **une seule facture par réservation** (`reservation_id` unique) et numéro de facture unique généré automatiquement (`INV-ANNEE-0001`).
- Gestion contrôlée du cycle de vie des factures : `ISSUED` → `PAID` ou `ISSUED` → `CANCELLED` (avec `payment_ref` lors du paiement).
- Intégration synchrone via **OpenFeign + Eureka** (`ReservationClient`) pour générer une facture depuis une réservation.
- Intégration asynchrone via **RabbitMQ** (`reservation.confirmed` → création sans doublon → publication `invoice.created`).

---

## 2. Ports et services utilisés

| Composant | Rôle | Nom Eureka | Port |
|---|---|---|---|
| **Eureka Server** | Registre de services | — | `8761` |
| **API Gateway** | Point d'entrée HTTP (`/api/invoices/**` → `lb://facturation`) | `API-GATEWAY` | `9000` |
| **facturation-service** | Microservice Facturation (PostgreSQL `facturation_db`) | `FACTURATION` | `8085` |
| **reservation-service** | Réservations (appel OpenFeign et événements) | `RESERVATION` | `8082` |
| **user-service** | Comptes, connexion et jetons | `USER` | `8087` |
| **PostgreSQL** | Base de données `facturation_db` | — | `5432` |
| **RabbitMQ** | Broker AMQP (`5672`) & interface Web (`15672`, `guest`/`guest`) | — | `5672` / `15672` |

URLs utiles :
- Gateway : `http://localhost:9000/api/invoices`
- Swagger UI (`facturation-service`) : `http://localhost:8085/swagger-ui/index.html`
- Swagger UI (`reservation-service`) : `http://localhost:8082/swagger-ui/index.html`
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
Depuis la racine du dépôt, pour la facturation seule (le projet complet : `docker compose up -d --build`) :

```powershell
# 1. Démarrer l'infrastructure de données (PostgreSQL et RabbitMQ)
docker compose up -d postgres rabbitmq

# 2. Démarrer Eureka
docker compose up -d --build eureka

# 3. Démarrer User (8087), la Gateway (9000), Hébergement (8088), Reservation (8082) et Facturation (8085)
docker compose up -d --build user-service api-gateway accommodation-service reservation-service facturation-service
```

### Option B — Lancement en local (Maven, Java 17)
1. **Infrastructure** : démarrer PostgreSQL (`5432`, base `facturation_db`, user/pass `stayeasy`) et RabbitMQ (`5672` / `15672`).
2. **Eureka Server** (`8761`) :
   ```powershell
   cd infra/eureka-server
   mvn spring-boot:run
   ```
3. **API Gateway** (`9000`) :
   ```powershell
   cd infra/api-gateway
   mvn spring-boot:run
   ```
4. **Reservation** (`8082`) :
   ```powershell
   cd Backend/reservation-service
   mvn spring-boot:run
   ```
5. **Facturation Service** (`8085`) :
   ```powershell
   cd Backend/facturation-service
   mvn spring-boot:run
   ```

Vérifier ensuite dans Eureka (`http://localhost:8761`) que `API-GATEWAY`, `FACTURATION` et `RESERVATION` sont bien enregistrés (`UP`).

---

## 5. Endpoints et exemples (`curl`)

Tous les endpoints sont accessibles directement sur `http://localhost:8085` **ou** via l'API Gateway sur `http://localhost:9000`.

**Un jeton est obligatoire** : ajouter `-H "Authorization: Bearer <jeton>"` à chaque exemple de ce guide. Le jeton est le champ `accessToken` renvoyé par `POST http://localhost:9000/api/auth/login` (`{"email": "...", "password": "..."}`). Les créations et modifications demandent un compte `PROPRIETAIRE`.

### 5.1 CRUD Factures (`/api/invoices`)

- **Lister les factures** (filtres optionnels `?userId=...&ownerId=...&status=ISSUED`) :
```bash
curl http://localhost:9000/api/invoices                 # tableau simple
curl "http://localhost:9000/api/invoices?page=0&size=10"  # avec pagination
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
- `503 Service Unavailable` : `reservation-service` ou RabbitMQ indisponible.

---

## 6. Explication des 2 scénarios

### Scénario 1 — Synchrone via OpenFeign (`POST /api/invoices/from-reservation/{reservationId}`)

```mermaid
sequenceDiagram
    participant Client
    participant Gateway as API Gateway (9000)
    participant Fact as facturation-service (8085)
    participant Eureka as Eureka (8761)
    participant Resa as reservation-service (8082)

    Client->>Gateway: POST /api/invoices/from-reservation/1
    Gateway->>Fact: Forward (lb://facturation)
    Fact->>Eureka: Résout "reservation"
    Fact->>Resa: Feign GET /api/reservations/1
    Resa-->>Fact: 200 JSON (id, roomId, roomLabel, userId, guestName, ownerId, checkIn, checkOut, nights, nightlyPrice, totalAmount, currency)
    Fact->>Fact: Crée Invoice (ISSUED) + InvoiceLine(s) dans PostgreSQL
    Fact-->>Gateway: 201 Created (InvoiceResponse + lines)
```

- **Qui appelle qui** : `facturation-service` appelle `reservation-service` via l'interface Feign `ReservationClient` résolue par Eureka.
- **Champs lus depuis Reservation** : `id`, `roomId`, `roomLabel`, `userId` / `guestId`, `guestName`, `ownerId`, `checkIn`, `checkOut`, `nights`, `nightlyPrice`, `totalAmount`, `currency`, `expiresAt`.
- **Gestion d'erreurs** :
  - `404` si la réservation n'existe pas.
  - `409` si une facture existe déjà pour ce `reservationId`.
  - `503` si `reservation-service` est arrêté ou absent d'Eureka.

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

## 7. Comment tester les 2 scénarios

### Tester le Scénario 1 (OpenFeign)
Une réservation faite sur le site reçoit déjà sa facture par RabbitMQ. Pour essayer l'appel synchrone, supprimer d'abord cette facture (`DELETE /api/invoices/{id}`), puis utiliser l'identifiant de la réservation (ici `1`) :

1. **Cas nominal (`201 Created`)** :
   ```bash
   curl -X POST http://localhost:9000/api/invoices/from-reservation/1
   ```
2. **Doublon (`409 Conflict`)** : relancer la même commande pour l'ID `1`.
3. **Réservation inexistante (`404 Not Found`)** :
   ```bash
   curl -X POST http://localhost:9000/api/invoices/from-reservation/999
   ```
4. **Service indisponible (`503 Service Unavailable`)** : arrêter Reservation (`docker compose stop reservation-service`), puis appeler :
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

- **Paiement en ligne** : simulé avec `PAYMENT_MOCK=true` ; avec `PAYMENT_MOCK=false` et une clé `test_`, `POST /api/invoices/{id}/pay-online` ouvre la page de test de Mollie.
- **Paiement simulé** : les endpoints `/pay` et `/verify` simulent la confirmation de paiement sans appel réel à un prestataire externe (Flouci / Stripe).
- **Sécurité Gateway sur `/api/invoices/**`** : un jeton du service User est obligatoire (rôles `VOYAGEUR_ETUDIANT`, `PROPRIETAIRE`, `ADMIN`). Le webhook Mollie ne passe donc pas par la Gateway : le paiement est confirmé au retour sur le site ou par le contrôle des échéances.


---

## 9. Règles métier complémentaires

1. **Numérotation automatique séquentielle (`INV-ANNEE-0001`)** :
   - Gérée par `InvoiceNumberGenerator` et la table `invoice_sequence` avec verrouillage pessimiste (`PESSIMISTIC_WRITE`) par année pour éviter tout doublon même en cas de créations simultanées.
2. **Calcul complet des montants** :
   - `subtotal` = somme des `line_total` (`quantity * unit_price`).
   - `discount_amount` = remise fixe ou calculée depuis `discountPercent` (jamais supérieure au sous-total).
   - `tax_amount` = `(subtotal - discount_amount) * app.invoice.tax-rate` (défaut `0.19`).
   - `total_amount` = `subtotal - discount_amount + tax_amount` (arrondi `BigDecimal` à 2 décimales `HALF_UP`, recalculé à chaque opération sur les lignes).
3. **Cycle de vie, échéance et annulation** :
   - `due_date` calculée par défaut à `created_at + app.invoice.due-days` (défaut `7` jours), remplacé par le délai de paiement de la partie 11.
   - Transitions autorisées : `ISSUED` → `PAID` ou `ISSUED` → `CANCELLED` uniquement. `PAID` et `CANCELLED` sont définitifs (`409 Conflict` sinon).
   - Annulation via `POST /api/invoices/{id}/cancel` avec `{ "reason": "..." }` obligatoire (`cancelled_at`, `cancel_reason`).
   - Suppression physique (`DELETE /api/invoices/{id}`) refusée avec `409 Conflict` si la facture est `PAID` ou `CANCELLED`.
   - Verrouillage optimiste (`@Version`) sur `invoice` pour détecter les modifications concurrentes (`409 Conflict`).
4. **Recherche, filtres et pagination** :
   - `GET /api/invoices` accepte `status`, `ownerId`, `userId`, `from`, `to`, `minAmount`, `maxAmount`, `page` (défaut `0`), `size` (défaut `10`, max `100`), `sort` (défaut `createdAt,desc`).
5. **Statistiques agrégées** :
   - `GET /api/invoices/stats?ownerId=...&from=...&to=...` calculé via requêtes d'agrégation JPA (`countByStatus`, `totalBilled`, `totalPaid`, `totalUnpaid`, `totalByMonth`).
6. **Règles d'accès par acteur** :
   - Chaque appel exige un jeton valide du service User (HS256 avec `JWT_SECRET`, émetteur `stayeasy-user-service`, audience `stayeasy-api`, expiration), sauf `/actuator/health` et le webhook Mollie. L'identité vient du jeton (`JwtIdentityProvider`), jamais d'un en-tête `X-User-…`.
   - `VOYAGEUR_ETUDIANT` : lecture, PDF, statistiques et paiement Mollie de ses propres factures (identifiant du compte). `PROPRIETAIRE` et `ADMIN` : toutes les factures et la gestion. Autres rôles : `403`. Sans jeton : `401`.
   - **Codes promo** : `GET`/`POST /api/invoices/promo-codes` et `PATCH /api/invoices/promo-codes/{code}` (`{"active": false}`), réservés à `PROPRIETAIRE` et `ADMIN` ; `POST` (`{"code": "NOEL10"}`) et `DELETE /api/invoices/{id}/promo-code` pour appliquer ou retirer un code sur une facture `ISSUED`. Un code par facture, une utilisation par visiteur, rendue si la facture est annulée.
7. **Réaction à `reservation.cancelled`** :
   - Une facture `ISSUED` passe à `CANCELLED` avec le motif `RESERVATION_CANCELLED`.
   - Une facture `PAID` reste `PAID` et reçoit `refund_required=true`. Traitement idempotent sans publication d'événement en retour.

### Colonnes ajoutées à `invoice` (et table `invoice_sequence`)
- `invoice` : `version`, `subtotal`, `discount_amount`, `tax_amount`, `due_date`, `cancelled_at`, `cancel_reason`, `refund_required`.
- `invoice_sequence` : `year` (PK), `next_value`.

### Exemples `curl.exe` (PowerShell)

```powershell
# 1 & 2. Créer une facture avec remise 10% (taxe 19% calculée automatiquement)
curl.exe -X POST http://localhost:9000/api/invoices -H "Content-Type: application/json" -d '{\"userId\":\"u1\",\"ownerId\":\"o1\",\"customerName\":\"Lina\",\"discountPercent\":10,\"lines\":[{\"description\":\"Séjour\",\"quantity\":2,\"unitPrice\":100.00}]}'

# 3. Annuler avec motif obligatoire
curl.exe -X POST http://localhost:9000/api/invoices/1/cancel -H "Content-Type: application/json" -d '{\"reason\":\"Changement de programme\"}'

# 4. Recherche paginée et filtrée
curl.exe "http://localhost:9000/api/invoices?status=ISSUED&minAmount=100&page=0&size=5&sort=totalAmount,desc"

# 5. Statistiques
curl.exe "http://localhost:9000/api/invoices/stats?ownerId=o1"

# 6. Accès par acteur (jeton du service User obligatoire, pour tous les exemples ci-dessus aussi)
curl.exe -H "Authorization: Bearer <jeton>" "http://localhost:9000/api/invoices"
```


### Échanges avec les autres microservices

| Message | Sens | Effet |
|---|---|---|
| `reservation.requested` / `reservation.confirmed` | reçu | crée la facture une seule fois par réservation |
| `reservation.cancelled` | reçu | annule la facture, ou la marque à rembourser si elle est payée |
| `invoice.paid` | publié | la réservation est confirmée ; le client et le propriétaire sont notifiés |
| `invoice.failed` | publié à l'échéance dépassée | la réservation est annulée |

`invoice.paid` et `invoice.failed` ne sont publiés que pour une facture liée à une réservation. L'e-mail du client est lu dans user-service avec `INTERNAL_API_TOKEN`. Les codes `ESCAPE10`, `ESCAPE15` et `ESCAPE20` de la roue du site sont créés au premier démarrage.

---

## 10. Résilience, PDF, Idempotence, Lignes automatiques & Bonus

1. **Résilience OpenFeign (Resilience4j)** :
   - `ReservationGateway` applique `@Retry(name = "reservationClient")` (3 tentatives avec backoff exponentiel) et `@CircuitBreaker(name = "reservationClient")` sur `ReservationClient`.
   - Les `404` ne sont jamais retentés et n'ouvrent pas le circuit breaker. En cas d'ouverture ou d'erreur réseau/5xx, le fallback renvoie `503 Service Unavailable`.
2. **Résilience RabbitMQ (DLQ)** :
   - `facturation.queue` est configurée avec `x-dead-letter-exchange=stayeasy.events.dlx` et `x-dead-letter-routing-key=reservation.confirmed.dlq`.
   - 3 tentatives avec délai croissant ; les messages invalides (JSON incorrect ou champs manquants) partent directement dans `reservation.confirmed.dlq`.
   - Endpoints admin : `GET /api/invoices/admin/dead-letters` et `POST /api/invoices/admin/dead-letters/requeue` (réservés à `PROPRIETAIRE` ou `ADMIN`).
3. **Export PDF** :
   - `GET /api/invoices/{id}/pdf` génère un PDF (`application/pdf`, `Content-Disposition: attachment; filename="facture-<num>.pdf"`) avec filigrane/mention `PAYÉE` ou `ANNULÉE`.
4. **Idempotence (`Idempotency-Key`)** :
   - `POST /api/invoices` accepte l'en-tête optionnel `Idempotency-Key` stocké dans `invoice.idempotency_key` (unique). Un second appel avec la même clé renvoie `200 OK` avec la facture existante.
5. **Lignes automatiques `FEE` et `TAX`** :
   - `invoice_line.line_type` (`ITEM`, `FEE`, `TAX`). Les lignes `FEE` et `TAX` sont régénérées automatiquement à chaque modification des lignes `ITEM`, sans double comptage ni modification manuelle possible.
6. **Validations avancées & Bonus** :
   - `app.invoice.max-lines` (défaut `20`), `app.invoice.allowed-currencies` (défaut `TND`), refus de deux lignes `ITEM` identiques (`409`).
   - `POST /api/invoices/{id}/duplicate` et `POST /api/invoices/{id}/mark-sent` (`invoice.sent_at`).

### Commandes `curl.exe` de test (PowerShell)

```powershell
# Idempotence : 1er appel -> 201, 2e appel -> 200 (même facture)
curl.exe -i -X POST http://localhost:9000/api/invoices -H "Content-Type: application/json" -H "Idempotency-Key: key-123" -d '{\"userId\":\"u1\",\"ownerId\":\"o1\",\"customerName\":\"Lina\",\"lines\":[{\"description\":\"Séjour\",\"quantity\":2,\"unitPrice\":100.00}]}'

# Export PDF
curl.exe -o facture-1.pdf http://localhost:9000/api/invoices/1/pdf

# Bonus : dupliquer et marquer comme envoyée
curl.exe -X POST http://localhost:9000/api/invoices/1/duplicate
curl.exe -X POST http://localhost:9000/api/invoices/1/mark-sent

# Provoquer le Circuit Breaker (503) en arrêtant Reservation
docker compose stop reservation-service
curl.exe -i -X POST http://localhost:9000/api/invoices/from-reservation/3

# DLQ RabbitMQ (visible aussi dans http://localhost:15672 -> Queues -> reservation.confirmed.dlq)
curl.exe http://localhost:9000/api/invoices/admin/dead-letters
curl.exe -X POST http://localhost:9000/api/invoices/admin/dead-letters/requeue
```


---

## 11. Annulation automatique des factures impayées & Email client

1. **Délai de paiement configurable (`app.invoice.payment-delay`, variable `PAYMENT_DELAY`, défaut `15m`)** :
   - À l'émission (`POST /api/invoices`, OpenFeign ou RabbitMQ), `due_date = created_at + payment-delay`. Si `dueDate` est fourni dans la requête, il est conservé (refusé `400` s'il est dans le passé).
2. **Job planifié (`OverdueInvoiceScheduler`, intervalle variable `OVERDUE_CHECK_INTERVAL`, défaut `1m`)** :
   - Recherche les factures `ISSUED` dont `due_date` est dépassée.
   - Si `gateway_payment_ref` est présent, vérifie d'abord Mollie (`GET /payments/{id}`) : si `"paid"` et montant/devise/numéro concordent, la facture passe à `PAID` sans annulation ni email ; si Mollie est indisponible, l'annulation est reportée au passage suivant.
   - Sinon, la facture passe à `CANCELLED` (`cancel_reason=NON_PAYEE`, `cancelled_at` renseigné) et un email français (HTML + texte) est envoyé via Spring Mail (`3` tentatives max, `cancellation_mail_sent_at`, `cancellation_mail_attempts`).
3. **Configuration Gmail (mot de passe d'application)** :
   - Activer la **validation en deux étapes** sur votre compte Google, puis créer un **mot de passe d'application** de 16 caractères et le renseigner dans `.env` (`MAIL_PASSWORD=...`, `MAIL_USERNAME=...`, `MAIL_FROM=...`, `APP_MAIL_ENABLED=true`).
   - Optionnel : `APP_MAIL_TEST_RECIPIENT` redirige tous les emails vers une adresse de test.
   - Optionnel : boîte de test locale, `docker compose --profile mailhog up -d mailhog` (SMTP `1025`, UI `http://localhost:8025`), avec les valeurs indiquées dans `.env.example`.

### Commandes `curl.exe` de test (PowerShell)

```powershell
# 1. Tester la configuration SMTP
curl.exe -X POST "http://localhost:9000/api/invoices/admin/send-test-mail?to=test@example.com"

# 2. Créer une facture avec customerEmail et une échéance courte (dans 5 secondes)
$due = (Get-Date).AddSeconds(5).ToString("yyyy-MM-ddTHH:mm:ss")
curl.exe -X POST http://localhost:9000/api/invoices -H "Content-Type: application/json" -d "{\"userId\":\"u1\",\"ownerId\":\"o1\",\"customerName\":\"Lina\",\"customerEmail\":\"client@example.com\",\"dueDate\":\"$due\",\"lines\":[{\"description\":\"Séjour\",\"quantity\":1,\"unitPrice\":100.00}]}"

# 3. Attendre 6 secondes puis déclencher manuellement le contrôle d'échéance
Start-Sleep -Seconds 6
curl.exe -X POST http://localhost:9000/api/invoices/admin/run-overdue-check

# 4. Vérifier que la facture est passée à CANCELLED (NON_PAYEE)
curl.exe "http://localhost:9000/api/invoices?status=CANCELLED"
```
