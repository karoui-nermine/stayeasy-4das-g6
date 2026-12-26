# Microservice Maintenance — StayEasy

## 1. Description

Le microservice **Maintenance** gère les problèmes techniques des chambres : fuite d'eau, panne électrique, climatisation, chauffage, serrure…

- Un **utilisateur** signale un problème sur une chambre.
- L'**administrateur / l'équipe technique** consulte les demandes, affecte un technicien et suit l'intervention jusqu'à la fin.
- Le service communique avec deux autres microservices :
  - **Accommodation**, en **synchrone** (OpenFeign) : avant d'enregistrer une demande, il vérifie que la chambre existe.
  - **Notification**, en **asynchrone** (RabbitMQ) : à la création et à la fin d'une intervention, il publie un événement sur RabbitMQ ; Notification consomme l'événement de fin (`maintenance.completed`) pour prévenir l'utilisateur.

## 2. Technologies

| Technologie | Rôle |
|---|---|
| Java 17 + Spring Boot 3.2.5 | Langage et framework |
| Spring Web | API REST |
| Spring Data JPA / Hibernate | Accès à la base, création automatique de la table |
| MySQL (XAMPP en local, `mysql:8.4` en Docker) | Base `maintenance_db` |
| Spring Validation | Contrôle des données reçues (`@NotBlank`, `@NotNull`…) |
| OpenFeign + Spring Cloud LoadBalancer | Appel synchrone vers Accommodation, par son **nom** Eureka |
| RabbitMQ + Spring AMQP | Publication d'événements asynchrones |
| Eureka Client | Enregistrement dans l'annuaire des services |
| Spring Cloud Gateway | Point d'entrée unique (port 9000, comme en TP) |
| springdoc-openapi | Swagger UI |
| Lombok | Génère getters/setters |
| Maven | Dépendances et compilation |
| Postman | Tests des API |
| Docker / Docker Compose | Exécution conteneurisée (optionnel) |

## 3. Architecture

### 3.1 Couches

```
com.stayeasy.maintenance
├── MaintenanceApplication.java   point d'entrée (@SpringBootApplication, @EnableDiscoveryClient,
│                                 @EnableFeignClients)
├── controller/   MaintenanceController     endpoints REST : reçoit la requête, appelle le Service
├── service/      MaintenanceService        logique métier : règles, appels Feign, publication RabbitMQ,
│                                           chiffres clés (getStats)
│                 SystemStatusService       état de l'architecture pour le frontend (Eureka + Actuator)
├── repository/   MaintenanceRepository     accès MySQL (JpaRepository + findByStatus, findByType…)
├── entity/       Maintenance               la table "maintenance"
├── enums/        MaintenanceStatus, MaintenanceType, MaintenancePriority
├── dto/          MaintenanceRequest, MaintenanceUpdateRequest, MaintenanceResponse,
│                 MaintenanceDetailsResponse, StatusRequest, AssignmentRequest,
│                 RoomDto, RoomStatusRequest, MaintenanceStatsResponse, SystemStatusResponse
├── mapper/       MaintenanceMapper         conversion Entity <-> DTO
├── exception/    GlobalExceptionHandler + ResourceNotFound(404), BadRequest(400),
│                 Conflict(409), BadGateway(502), ServiceUnavailable(503), ErrorResponse
├── client/       AccommodationClient       interface OpenFeign (scénario 1)
├── config/       RabbitMQConfig            exchange + convertisseur JSON (scénario 2)
│                 OpenApiConfig             Swagger
├── producer/     MaintenanceProducer       producteur RabbitMQ (scénario 2)
│                 MaintenanceEvent          contenu du message RabbitMQ
└── health/       MaintenanceHealthIndicator  indicateur de santé personnalisé (Actuator)
```

**Trajet d'une requête :** `Controller → Service → Repository → MySQL`. Le Controller ne contient aucune règle ; le Service décide ; le Repository enregistre.

### 3.2 Communication entre microservices

```
Postman / Angular
   │  http://localhost:9000/api/maintenances/...
   ▼
API Gateway :9000 ── route /api/maintenances/** -> lb://maintenance ──► Eureka :8761 (« où est maintenance ? »)
   │
   ▼
MAINTENANCE :8083 ──► MySQL (maintenance_db)
   │
   ├── SCÉNARIO 1 – SYNCHRONE (OpenFeign) ─────────► ACCOMMODATION :8081
   │     GET /api/rooms/{id}  « la chambre existe ? »  (on ATTEND la réponse)
   │     PUT /api/rooms/{id}/status  EN_MAINTENANCE / DISPONIBLE
   │
   └── SCÉNARIO 2 – ASYNCHRONE (RabbitMQ)
         exchange "stayeasy.events" (topic)
           ├─ routing key "maintenance.completed" ──► queue "notification.queue" ─► NOTIFICATION :8086
           │                                           (on N'ATTEND PAS de réponse)
           └─ routing key "maintenance.created"   ──► aucune queue abonnée pour l'instant
                                                       (Notification n'écoute que maintenance.completed)
```

### 3.3 Modèle de données

Table `maintenance`, créée automatiquement par Hibernate (`ddl-auto=update`) :

| Colonne | Type | Remarque |
|---|---|---|
| `id` | bigint, auto-increment | clé primaire |
| `title` | varchar(150) | obligatoire |
| `description` | varchar(1000) | |
| `type` | enum | PLOMBERIE, ELECTRICITE, CLIMATISATION, CHAUFFAGE, SERRURERIE, AUTRE |
| `status` | enum | PENDING, IN_PROGRESS, COMPLETED, CANCELLED |
| `priority` | enum | LOW, MEDIUM (défaut), HIGH |
| `room_id` | bigint | chambre d'Accommodation (vérifiée par Feign) |
| `reporter_id` | varchar | utilisateur qui signale (prévenu par Notification) |
| `assigned_technician_id` | varchar | technicien affecté |
| `report_date`, `updated_at`, `completed_at` | datetime | remplies automatiquement (`@PrePersist`, `@PreUpdate`, fin d'intervention) |
| `room_sync_pending` | bit | `true` si la mise à jour du statut de la chambre a échoué |

**Cycle de vie (règles métier) :**

```
PENDING ──(technicien affecté)──► IN_PROGRESS ──► COMPLETED
   │                                  │
   └──────────────────────────────────┴──────────► CANCELLED
```
- On ne peut pas passer en `IN_PROGRESS` sans technicien → **409**.
- On ne peut terminer qu'une intervention `IN_PROGRESS` → sinon **409**.
- Une demande `COMPLETED` ou `CANCELLED` est clôturée : plus aucune modification → **409**.

## 4. Configuration

| Élément | Valeur |
|---|---|
| Port | **8083** (`server.port`) |
| Nom Eureka | **maintenance** (`spring.application.name`) → affiché `MAINTENANCE` |
| Route Gateway | `/api/maintenances/**` → `lb://maintenance` |
| Base MySQL | **maintenance_db** (créée automatiquement : `createDatabaseIfNotExist=true`) |
| RabbitMQ | `localhost:5672`, `guest/guest`, exchange **stayeasy.events** |
| Routing keys publiées | **maintenance.created**, **maintenance.completed** |
| Consommateur | Notification : queue **notification.queue**, abonnée à **maintenance.completed** |
| Service appelé par Feign | **accommodation** (`GET /api/rooms/{id}`, `PUT /api/rooms/{id}/status`) |
| Délais Feign | connexion 2 s, lecture 5 s |
| Logs Feign | `logger-level=basic` : chaque appel est affiché (`---> GET http://accommodation/api/rooms/1`) |
| Swagger | http://localhost:8083/swagger-ui.html |
| Actuator | http://localhost:8083/actuator/health, `/info`, `/metrics`, `/loggers` |
| Santé dans Eureka | `eureka.client.healthcheck.enabled=true` : si MySQL tombe, MAINTENANCE passe DOWN dans Eureka |

**Un seul fichier de configuration : `application.properties`.** La syntaxe `${DB_URL:valeur}` signifie : « prends la variable d'environnement `DB_URL` si elle existe, sinon `valeur` ». Les valeurs par défaut sont celles de Docker (MySQL `root/root`) ; `docker-compose.yml` fournit `DB_URL`, `EUREKA_URL` et `RABBIT_HOST`.

En local, ce qui est propre au PC (le mot de passe MySQL de XAMPP est vide) n'est pas écrit dans le projet : il est donné **au lancement** (voir 5.1).

## 5. Lancement

### 5.1 En local (sans Docker) — mode utilisé pour la démonstration

**Prérequis**
1. **XAMPP Control Panel** → bouton **Start** sur la ligne **MySQL** (port 3306). Les bases `maintenance_db`, `notification_db` et `accommodation_db` sont créées automatiquement au premier démarrage.
2. **RabbitMQ** démarré (service Windows « RabbitMQ », démarrage automatique). Interface : http://localhost:15672 (`guest` / `guest`).
3. **Java 17**, installé par IntelliJ dans `%USERPROFILE%\.jdks`.
4. **Keycloak sans Docker** (connexion à l'interface Angular, port 8180) : voir ci-dessous.

**Keycloak sans Docker**
1. Télécharger Keycloak (archive `.zip`, https://www.keycloak.org/downloads) et l'extraire. Keycloak 26 demande **Java 21** (aussi installable par IntelliJ dans `%USERPROFILE%\.jdks`).
2. Copier `infra/keycloak/stayeasy-realm.json` dans le dossier `data\import\` de Keycloak, en ajoutant `"http://localhost:4200/*"` dans `redirectUris` du client `stayeasy-frontend` (le fichier du projet ne prévoit que le port 3000 du frontend en Docker).
3. Lancer, dans le dossier de Keycloak :
   ```powershell
   $env:JAVA_HOME = "$env:USERPROFILE\.jdks\<jdk-21>"
   $env:KC_BOOTSTRAP_ADMIN_USERNAME = 'admin'; $env:KC_BOOTSTRAP_ADMIN_PASSWORD = 'admin'
   bin\kc.bat start-dev --http-port=8180 --import-realm
   ```
   Dans IntelliJ, la même chose sans fenêtre de commande : configuration **JAR Application** sur `lib\quarkus-run.jar` de Keycloak, *Program arguments* `start-dev --http-port=8180 --import-realm`, *JRE* = Java 21, variables d'environnement `KC_BOOTSTRAP_ADMIN_USERNAME=admin` et `KC_BOOTSTRAP_ADMIN_PASSWORD=admin`, et en *VM options* les options Java que `bin\kc.bat` passe à Java (dont `-Dkc.home.dir=<dossier de Keycloak>`).
4. Vérifier http://localhost:8180/realms/stayeasy (console d'administration : http://localhost:8180, `admin` / `admin`). Comptes de démonstration du realm : `tech` / `tech` (EQUIPE_TECHNIQUE), `proprio` / `proprio` (PROPRIETAIRE), `voyageur` / `voyageur`.

**Réglages donnés au lancement** (dans IntelliJ : *Run → Edit Configurations…*). Aucun fichier des autres services n'est modifié :

| Service | Port | Réglage au lancement |
|---|---|---|
| Eureka | 8761 | aucun |
| Accommodation | 8081 | variable d'environnement `SPRING_APPLICATION_JSON` (MySQL de XAMPP, base `accommodation_db`) + driver MySQL ajouté au classpath (*Modify options → Modify classpath* : `mysql-connector-j-8.3.0.jar` du dossier `.m2`), car il est prévu pour PostgreSQL, non installé |
| Notification | 8086 | variable d'environnement `SPRING_APPLICATION_JSON` (MySQL de XAMPP, base `notification_db`) |
| Maintenance | 8083 | variable d'environnement `SPRING_APPLICATION_JSON` = `{"spring.datasource.password":"","eureka.instance.ip-address":"127.0.0.1"}` |
| Gateway | 9000 (dans `application.properties`) | VM options : `-Dgateway.security.enabled=false -Deureka.instance.ip-address=127.0.0.1` (Postman sans jeton Keycloak) |

Valeur de `SPRING_APPLICATION_JSON` pour Accommodation (remplacer `accommodation_db` par `notification_db` pour Notification) :
```json
{"spring.datasource.url":"jdbc:mysql://localhost:3306/accommodation_db?createDatabaseIfNotExist=true&allowPublicKeyRetrieval=true&useSSL=false","spring.datasource.username":"root","spring.datasource.password":"","eureka.instance.ip-address":"127.0.0.1"}
```
`SPRING_APPLICATION_JSON` est prioritaire sur `application.properties` : les fichiers du projet gardent les valeurs de Docker.

Sur le PC de démonstration, ces réglages sont enregistrés dans les configurations IntelliJ du poste (dossier `.idea` d'IntelliJ, **hors du dépôt git** : rien n'est poussé sur GitHub) : `0 - Keycloak (connexion)`, `1 - Eureka`, `2 - Accommodation (local)`, `3 - Notification (local)`, `4 - Maintenance (local)`, `5 - Gateway (local)`, `6 - Frontend (interface)` (`npm start` du dossier `Frontend`), et **`StayEasy - tout lancer (local)`** qui lance les 7 d'un coup. **D'abord XAMPP → Start sur MySQL**, puis choisir `StayEasy - tout lancer (local)` dans la liste en haut d'IntelliJ → ▶, attendre 1 à 2 minutes, puis vérifier http://localhost:8761 et http://localhost:4200/#maintenance. Arrêter un service : carré rouge dans l'onglet *Run* (ou *Services*).

Pour une **2e instance** de Maintenance (atelier Eureka, montée en charge) : la configuration `4b - Maintenance instance 2 (local)` est une copie de `4 - Maintenance (local)` avec, dans *VM options*, `-Dserver.port=8093` (comme `-Dserver.port=8091` dans l'atelier). Voir §11.

> ▶ directement à côté de `main` dans `MaintenanceApplication.java` lance Maintenance **sans** ces réglages → erreur `Access denied for user 'root'` avec XAMPP. Utiliser `4 - Maintenance (local)`.

> Erreur `Communications link failure ... Connection refused` au démarrage = MySQL n'est pas démarré : XAMPP → **Start** sur MySQL. Si MySQL refuse de démarrer, vérifier dans le Gestionnaire des tâches qu'aucun ancien `mysqld.exe` n'est resté bloqué.

> Lancée avec `-Dgateway.security.enabled=false`, la Gateway **n'exige pas de jeton Keycloak** (interrupteur dans `SecurityConfig`) : les tests Postman restent simples. Keycloak protège l'interface Angular (connexion obligatoire) et le frontend envoie quand même son jeton. Sans ce réglage, la sécurité Keycloak normale s'applique : Keycloak doit tourner et chaque requête doit porter un jeton (sinon **401**).

### 5.2 Avec Docker Compose

```powershell
docker compose up --build
```
Attention aux conflits de ports avec les outils installés sur le PC : arrêter **MySQL dans XAMPP** (3306) et le **service Windows RabbitMQ** (5672/15672) avant de lancer Docker. En Docker, la Gateway exige un jeton Keycloak avec le rôle `EQUIPE_TECHNIQUE` ou `PROPRIETAIRE` : obtenir un jeton auprès de Keycloak (http://localhost:8180, compte de démonstration `tech`, client `stayeasy-frontend`) puis, dans Postman, **Authorization → Bearer Token**.

## 6. Endpoints (toujours via la Gateway : `http://localhost:9000`)

| # | Méthode | URL | Description | Corps JSON | Codes |
|---|---|---|---|---|---|
| 0a | GET | `/api/maintenances/stats` | Chiffres clés pour le tableau de bord : nombre par statut, type et priorité, chambres à resynchroniser, durée moyenne d'une intervention | — | 200 |
| 0b | GET | `/api/maintenances/system` | État de l'architecture vu par Maintenance : instance qui répond (`maintenance:8083`), MySQL et RabbitMQ (Actuator), services inscrits dans Eureka (`DiscoveryClient`) | — | 200 |
| 1 | POST | `/api/maintenances` | Créer une demande (Feign + événement `maintenance.created`) | `MaintenanceRequest` | 201, 400, 404, 503 |
| 2 | GET | `/api/maintenances` | Lister (filtres optionnels `?status=` et `?type=`) | — | 200, 400 |
| 3 | GET | `/api/maintenances/{id}` | Consulter par ID | — | 200, 404 |
| 3b | GET | `/api/maintenances/{id}/details` | Consulter la demande **enrichie avec sa chambre** (appel Feign vers Accommodation) | — | 200, 404, 502, 503 |
| 4 | PUT | `/api/maintenances/{id}` | Modifier (titre, description, type, priorité) | `MaintenanceUpdateRequest` | 200, 400, 404, 409 |
| 5 | DELETE | `/api/maintenances/{id}` | Supprimer | — | 204, 404 |
| 6 | PATCH | `/api/maintenances/{id}/status` | Changer le statut | `{"status": "IN_PROGRESS"}` | 200, 400, 404, 409 |
| 7 | PATCH | `/api/maintenances/{id}/assign` | Affecter un technicien | `{"technicianId": "tech-01"}` | 200, 400, 404, 409 |
| 8a | GET | `/api/maintenances/status/{status}` | Demandes par statut | — | 200, 400 |
| 8b | GET | `/api/maintenances/type/{type}` | Demandes par type | — | 200, 400 |
| 9 | PATCH | `/api/maintenances/{id}/complete` | Terminer (événement `maintenance.completed`) | — | 200, 404, 409 |

**Exemple : créer une demande**
```http
POST http://localhost:9000/api/maintenances
Content-Type: application/json

{
  "title": "Fuite d'eau sous le lavabo",
  "description": "L'eau coule en continu",
  "type": "PLOMBERIE",
  "priority": "HIGH",
  "roomId": 1,
  "reporterId": "user-01"
}
```
Réponse **201 Created** :
```json
{
  "id": 1,
  "title": "Fuite d'eau sous le lavabo",
  "type": "PLOMBERIE",
  "status": "PENDING",
  "priority": "HIGH",
  "roomId": 1,
  "description": "L'eau coule en continu",
  "reporterId": "user-01",
  "assignedTechnicianId": null,
  "reportDate": "2026-12-05T18:59:36.21",
  "updatedAt": "2026-12-05T18:59:36.21",
  "completedAt": null,
  "roomSyncPending": false
}
```

**Format des erreurs** (toutes les erreurs ont la même forme, grâce au `GlobalExceptionHandler`) :
```json
{
  "timestamp": "2026-12-05T18:59:36.24",
  "status": 404,
  "error": "Not Found",
  "message": "La chambre 99999 n'existe pas : demande de maintenance refusée"
}
```

| Code | Quand ? |
|---|---|
| 400 Bad Request | champ obligatoire manquant, valeur d'enum inconnue (`"type": "PISCINE"`), JSON mal formé |
| 404 Not Found | demande inexistante, ou **chambre inexistante chez Accommodation** (scénario 1) |
| 409 Conflict | règle métier : démarrer sans technicien, terminer une demande `PENDING`, modifier une demande clôturée |
| 502 Bad Gateway | Accommodation a répondu, mais son JSON est **illisible** pour `RoomDto` (scénario 1) |
| 503 Service Unavailable | **Accommodation ne répond pas** (scénario 1) |

## 7. Scénario 1 — OpenFeign (synchrone)

**Principe.** Avant d'enregistrer une demande, Maintenance demande à Accommodation : « la chambre `roomId` existe-t-elle ? » et **attend la réponse**.
- `AccommodationClient` est une simple **interface** annotée `@FeignClient(name = "accommodation")` ; Spring génère le code HTTP.
- `name = "accommodation"` est le **nom Eureka** : Feign demande l'adresse à Eureka, aucune URL n'est écrite en dur.
- `@EnableFeignClients` dans `MaintenanceApplication` active Feign.
- `RoomDto` reprend les clés du JSON renvoyé par Accommodation : Feign convertit la réponse en objet Java.
- **Trajet d'un appel** (comme dans l'atelier 3) : `accommodationClient.getRoom(1)` → Feign construit `GET http://accommodation/api/rooms/1` → Spring Cloud LoadBalancer remplace `accommodation` par l'adresse d'une instance lue dans Eureka → la réponse JSON devient un `RoomDto`.
- Chaque appel est affiché dans la console de Maintenance (`logger-level=basic`) :
  ```
  [AccommodationClient#getRoom] ---> GET http://accommodation/api/rooms/1 HTTP/1.1
  [AccommodationClient#getRoom] <--- HTTP/1.1 200 (15ms)
  ```
- **Gestion des erreurs distantes** dans `MaintenanceService.fetchRoom()` :

  | Situation | Exception | Réponse de Maintenance |
  |---|---|---|
  | Chambre introuvable | `FeignException.NotFound` | **404**, la demande est **refusée** et **rien n'est enregistré** |
  | Réponse JSON illisible pour `RoomDto` | `DecodeException` | **502** Bad Gateway |
  | Service arrêté, absent d'Eureka, trop lent | `RetryableException` / autre `FeignException` | **503** Service Unavailable |

  `DecodeException` hérite de `FeignException` : elle est attrapée avant.
- `GET /api/maintenances/{id}/details` renvoie la demande **enrichie avec sa chambre** : la demande vient de `maintenance_db`, la chambre est demandée à Accommodation par Feign (comme la candidature enrichie de l'atelier 3).
- Après l'enregistrement, Maintenance passe la chambre en `EN_MAINTENANCE`, puis en `DISPONIBLE` à la fin, à l'annulation ou à la suppression — **seulement si aucune autre demande n'est encore ouverte sur la même chambre** (`existsByRoomIdAndStatusInAndIdNot` dans `MaintenanceRepository`) ; sinon elle reste `EN_MAINTENANCE`. Cette mise à jour est **non bloquante** : si elle échoue, la demande reste valide et `roomSyncPending = true`.

**Démonstration**
| Étape | Action (Postman) | Résultat attendu |
|---|---|---|
| 1 | `POST /api/rooms` (body au §9) | 201, chambre créée (id 1) |
| 2 | `POST /api/maintenances` avec `"roomId": 1` | **201**, statut PENDING ; console : `---> GET http://accommodation/api/rooms/1` puis `[Feign] Chambre 1 trouvee chez Accommodation` |
| 3 | `GET /api/rooms/1` | statut `EN_MAINTENANCE` |
| 3b | `GET /api/maintenances/{id}/details` | **200** : `{ "maintenance": {...}, "room": { "id": 1, "number": "101", "status": "EN_MAINTENANCE", ... } }` |
| 4 | `POST /api/maintenances` avec `"roomId": 99999` | **404** « La chambre 99999 n'existe pas : demande de maintenance refusée » ; aucune ligne ajoutée en base |
| 5 | Arrêter Accommodation dans IntelliJ (carré rouge), refaire l'étape 2 | **503** « Le service Accommodation est indisponible… » |
| 6 | Relancer Accommodation dans IntelliJ (▶ sur `2 - Accommodation (local)`), attendre ~1 minute (le temps qu'Eureka le revoie) | la création refonctionne (201) |

## 8. Scénario 2 — RabbitMQ (asynchrone)

**Vocabulaire**
| Terme | Dans StayEasy |
|---|---|
| **Producer** | `MaintenanceProducer` (Maintenance), comme `JobProducer` dans l'atelier RabbitMQ |
| **Exchange** | `stayeasy.events`, de type *topic*, commun à tous les services |
| **Routing key** | `maintenance.created`, `maintenance.completed` |
| **Queue** | `notification.queue` (créée par Notification, reliée à l'exchange avec la routing key `maintenance.completed`) |
| **Consumer** | `NotificationEventListener` (`@RabbitListener(queues = "notification.queue")`) |

**REST/Feign ou RabbitMQ ?**
- **Feign (synchrone)** : on a **besoin de la réponse** pour décider (la chambre existe-t-elle ?). Si Accommodation est arrêté, la création échoue (503).
- **RabbitMQ (asynchrone)** : on **informe** sans attendre. Si Notification est arrêté, l'intervention est quand même terminée ; le message **attend dans la queue** et sera traité au redémarrage.

**Déroulement.** À la création (`create()`) et à la fin (`complete()`), le Service appelle `MaintenanceProducer`, qui envoie un `MaintenanceEvent` en JSON :
```json
{
  "eventId": "71af0c3a-3553-4344-80d2-39c48777a056",
  "eventType": "maintenance.completed",
  "occurredAt": "2026-12-05T19:01:14.002974600",
  "maintenanceId": 3,
  "title": "Climatiseur en panne",
  "maintenanceType": "CLIMATISATION",
  "status": "COMPLETED",
  "priority": "HIGH",
  "roomId": 1,
  "userId": "user-03",
  "technicianId": "tech-01"
}
```
**Qui reçoit quoi ?** Notification a relié sa queue `notification.queue` à la routing key `maintenance.completed` : il reçoit l'événement de fin et enregistre pour `userId` la notification « Intervention terminée ».
L'événement `maintenance.created` est publié lui aussi, mais aucune queue n'est abonnée à cette routing key pour l'instant : RabbitMQ ne le livre donc à personne. C'est le principe *publish/subscribe* : le producteur publie, et **chaque consommateur choisit les routing keys qui l'intéressent**. Si l'équipe Notification veut aussi prévenir à la création, il lui suffit d'ajouter un binding `maintenance.created`, sans rien changer dans Maintenance.

**Démonstration**
| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | Créer une demande (`reporterId: "user-01"`) | 201 ; console de Maintenance : `[RabbitMQ] Evenement publie -> exchange=stayeasy.events, routingKey=maintenance.created` |
| 2 | Affecter un technicien → `IN_PROGRESS` → `PATCH /complete` | console de Maintenance : `[RabbitMQ] Evenement publie -> ... routingKey=maintenance.completed` |
| 3 | `GET /api/notifications?userId=user-01` | notification « Intervention terminée », créée par Notification à partir du message |
| 4 | **Effet asynchrone :** arrêter Notification dans IntelliJ (carré rouge), puis créer → affecter → démarrer → terminer une autre demande | 200 quand même ; dans http://localhost:15672 → **Queues** → `notification.queue` : 1 message *Ready* (bouton **Get messages** pour voir le JSON) |
| 5 | Relancer Notification dans IntelliJ (▶ sur `3 - Notification (local)`) | le message est consommé (*Ready* repasse à 0) et la notification est créée |
| 6 *(optionnel)* | Voir aussi `maintenance.created`, sans toucher à Notification : RabbitMQ → **Queues** → *Add a new queue* `demo.maintenance` → ouvrir la queue → **Bindings** : *From exchange* `stayeasy.events`, *Routing key* `maintenance.*` → **Bind**. Créer une demande, puis **Get messages** | le message `maintenance.created` apparaît : c'est le routage par routing key du *topic exchange*. Supprimer ensuite la queue (**Delete queue**) |

Dans l'interface RabbitMQ : onglet **Exchanges** → `stayeasy.events` → **Bindings** pour voir les routing keys reliées à `notification.queue`.

## 9. Tests avec Postman

Toutes les requêtes passent par la Gateway : `http://localhost:9000`. Pour les `POST`, `PUT` et `PATCH` : **Body → raw → JSON**.

Préparation, une chambre dans Accommodation : `POST /api/rooms`
```json
{ "number": "101", "type": "DOUBLE", "capacity": 2, "price": 80, "status": "DISPONIBLE", "accommodationId": 1 }
```

| Ordre | Requête | Résultat attendu |
|---|---|---|
| 1 | `POST /api/maintenances` (body du §6, avec l'`id` de la chambre) | 201, `PENDING` |
| 2 | `GET /api/maintenances`, `GET /api/maintenances/{id}`, puis `GET /api/maintenances/{id}/details` | 200 ; `details` contient aussi la chambre (Feign) |
| 3 | `PUT /api/maintenances/{id}` | 200, demande modifiée |
| 4 | `GET /api/maintenances/status/PENDING`, `/type/PLOMBERIE`, `?status=PENDING&type=PLOMBERIE` | 200, listes filtrées |
| 5 | `PATCH /{id}/assign` `{"technicianId":"tech-01"}` → `PATCH /{id}/status` `{"status":"IN_PROGRESS"}` → `PATCH /{id}/complete` | 200, puis `COMPLETED` |
| 6 | Scénario 1 : `POST /api/maintenances` avec `"roomId": 99999`, puis avec Accommodation arrêté (§7) | 404, puis 503 |
| 7 | Scénario 2 : `GET /api/notifications?userId=user-01` | notification « Intervention terminée » |
| 8 | Erreurs : body sans `type`, `"type": "PISCINE"`, `IN_PROGRESS` sans technicien | 400, 400, 409 |
| 9 | `PATCH /{id}/status` `{"status":"CANCELLED"}` sur une autre demande, puis `DELETE /{id}` | 200, puis 204 |

## 10. Vérifications

| Quoi | Comment | Attendu |
|---|---|---|
| Connexion MySQL | http://localhost:8083/actuator/health | `"db": {"status": "UP", "details": {"database": "MySQL"}}` |
| Table créée | XAMPP → **Start** sur Apache, puis http://localhost/phpmyadmin → `maintenance_db` → `maintenance` | les 13 colonnes du §3.3 |
| Données | `C:\xampp\mysql\bin\mysql.exe -uroot maintenance_db -e "SELECT id,title,type,status FROM maintenance;"` | les demandes créées |
| Eureka | http://localhost:8761 | `MAINTENANCE`, `ACCOMMODATION`, `NOTIFICATION`, `API-GATEWAY` UP |
| Gateway | `GET http://localhost:9000/api/maintenances` | même résultat qu'en direct sur 8083 |
| RabbitMQ | http://localhost:15672 → Queues / Exchanges | `notification.queue`, `stayeasy.events` |
| SQL généré | console de Maintenance (`spring.jpa.show-sql=true`) | `insert into maintenance ...` |
| Appels Feign | console de Maintenance | `---> GET http://accommodation/api/rooms/1 HTTP/1.1` |
| Informations | http://localhost:8083/actuator/info | `{"app": {"name": "Maintenance", "version": "1.0.0", ...}}` |
| Métriques | http://localhost:8083/actuator/metrics/http.server.requests | `COUNT` = nombre de requêtes traitées, `MAX` = la plus lente |
| Swagger | http://localhost:8083/swagger-ui.html | les endpoints, avec leurs codes de réponse |

## 11. Correspondance avec les ateliers du cours

Le microservice applique la démarche de chaque atelier. Ce qui est propre à un autre service (le serveur Eureka, la configuration de la Gateway, le consommateur Notification) appartient à son équipe : il est seulement utilisé ici.

| Atelier | Ce que demande l'atelier | Dans Maintenance |
|---|---|---|
| **Eureka (partie 1)** | dépendance `eureka-client`, `@EnableDiscoveryClient`, `spring.application.name`, `defaultZone`, `register-with-eureka`, `fetch-registry`, `prefer-ip-address` | `pom.xml`, `MaintenanceApplication`, `application.properties` |
| | lancer plusieurs instances (`-Dserver.port=...`) | configuration `4b - Maintenance instance 2 (local)` (port 8093) |
| **Communication synchrone (OpenFeign)** | `@EnableFeignClients`, `@FeignClient(name = "<nom Eureka>")`, DTO qui reprend le JSON, aucune URL en dur | `AccommodationClient`, `RoomDto` |
| | règles métier : la ressource distante doit exister (404), 409 pour les règles | `create()` refuse une chambre inexistante (404) ; workflow (409) |
| | erreurs distantes : `NotFound` → 404, `DecodeException` → 502, `RetryableException`/`FeignException` → 503 | `MaintenanceService.fetchRoom()` + `GlobalExceptionHandler` |
| | une ressource enrichie par appel Feign | `GET /api/maintenances/{id}/details` |
| | voir les lignes `---> GET http://...` dans la console | `logger-level=basic` |
| **API Gateway** | route dynamique `lb://<service>`, load balancing entre instances | route `/api/maintenances/**` → `lb://maintenance` ; 2 instances (démo ci-dessous) |
| | documentation OpenAPI : `springdoc`, `@Tag`, `@Operation`, `@ApiResponse` | `MaintenanceController`, http://localhost:8083/swagger-ui.html |
| | tests Postman passant par la Gateway | §9 (port 9000) |
| **RabbitMQ** | `spring-boot-starter-amqp`, connexion `spring.rabbitmq.*`, producteur avec `RabbitTemplate.convertAndSend`, la queue est déclarée par le consommateur | `MaintenanceProducer`, `RabbitMQConfig` ; queue `notification.queue` déclarée par Notification |
| | test : arrêter le consommateur, le message attend (*Ready*), puis il est consommé au redémarrage | §8, étapes 4 et 5 |
| **Observabilité (Actuator)** | `health`, `info`, `metrics` exposés, `show-details=always`, `info.app.*` + `management.info.env.enabled=true` | `application.properties` |
| | `eureka.client.healthcheck.enabled=true` : un service malade passe DOWN dans Eureka | `application.properties` (démo ci-dessous) |
| | changer le niveau des logs sans redémarrer (`/actuator/loggers`) | exposé (démo ci-dessous) |
| | écrire un `HealthIndicator` personnalisé | `MaintenanceHealthIndicator` (composant `maintenance` dans `/health`) |

**Démo : 2 instances et load balancing (ateliers Eureka et API Gateway)**
1. Avec tous les services lancés, lancer aussi `4b - Maintenance instance 2 (local)`.
2. http://localhost:8761 → la ligne **MAINTENANCE** affiche **2 instances** (ports 8083 et 8093).
3. Attendre ~30 s (le temps que la Gateway relise Eureka), puis envoyer plusieurs fois `GET http://localhost:9000/api/maintenances`.
4. Les lignes `select ... from maintenance` apparaissent **à tour de rôle** dans les deux consoles : c'est le **Round Robin**, l'algorithme par défaut de Spring Cloud LoadBalancer.

**Démo : Actuator**
| Étape | Action | Résultat attendu |
|---|---|---|
| 1 | http://localhost:8083/actuator/health | `UP` ; composants `db`, `rabbit`, `discoveryComposite`, `diskSpace`, `ping` et **`maintenance`** (indicateur personnalisé : demandes en attente, en cours, chambres à synchroniser) |
| 2 | Dans Eureka, cliquer sur l'instance MAINTENANCE | ouvre `/actuator/info` (nom, version, description, équipe) |
| 3 | Appeler plusieurs fois l'API, puis http://localhost:8083/actuator/metrics/http.server.requests | `COUNT` et `MAX` ; variante `?tag=status:200` |
| 4 | Postman : `POST http://localhost:8083/actuator/loggers/com.stayeasy.maintenance.service`, body `{"configuredLevel": "WARN"}` | 204 ; les logs `INFO` du Service disparaissent **sans redémarrer**. Remettre avec `{"configuredLevel": null}` |
| 5 | XAMPP → **Stop** sur MySQL, puis rappeler `/actuator/health` | `db` → **DOWN** (code HTTP 503) ; après ~30 s, MAINTENANCE passe **DOWN** dans le dashboard Eureka et la Gateway ne l'appelle plus |
| 6 | XAMPP → **Start** sur MySQL | `/actuator/health` repasse UP, puis MAINTENANCE repasse UP dans Eureka |

## 12. Checklist de validation

- [ ] XAMPP MySQL démarré, RabbitMQ démarré
- [ ] `StayEasy - tout lancer (local)` lancé dans IntelliJ, 4 services visibles dans Eureka
- [ ] `/actuator/health` → `db`, `rabbit` et `maintenance` UP ; `/actuator/info` rempli
- [ ] Tous les appels Postman passent par **9000** (Gateway), pas par 8083
- [ ] CRUD complet + filtres par statut et par type, demande enrichie `/{id}/details`
- [ ] Workflow : affecter → IN_PROGRESS → terminer (et refus 409 si on saute une étape)
- [ ] Scénario 1 : 201 (chambre existante) / 404 (inexistante) / 503 (Accommodation arrêté) ; lignes `---> GET http://accommodation/...` dans la console
- [ ] Scénario 2 : log « Evenement publie », notification « Intervention terminée », message en attente quand Notification est arrêté
- [ ] Bonus : 2 instances dans Eureka et répartition Round Robin par la Gateway
- [ ] Interface Angular http://localhost:4200/#maintenance : connexion Keycloak (`tech` / `tech`), page Vue d'ensemble, bouton « Suivi des interventions » → page Suivi (voir §14)
- [ ] Savoir expliquer : couches, `${VAR:défaut}`, `ddl-auto=update`, `@FeignClient(name=...)`, `lb://`, exchange/queue/routing key, synchrone vs asynchrone, `healthcheck.enabled`

## 13. Modifications faites hors du microservice (à signaler à l'équipe)

**Accommodation et Notification : aucune modification.** Les configurations IntelliJ leur passent seulement des réglages au démarrage (voir §5.1).

| Fichier | Modification | Pourquoi |
|---|---|---|
| `api-gateway/.../SecurityConfig.java` | interrupteur `gateway.security.enabled` (vrai par défaut) | sans Docker, Keycloak ne tourne pas : lancée avec `-Dgateway.security.enabled=false`, la Gateway accepte les requêtes sans jeton. Par défaut et en Docker, la sécurité Keycloak est inchangée |
| `api-gateway/.../application.yml` → `application.properties` | même contenu, écrit en `.properties` comme dans l'atelier API Gateway (méthode 2 : `spring.cloud.gateway.routes[0].id=...`) ; `server.port=9000` | format et port de la Gateway comme en TP |
| `docker-compose.yml` | `api-gateway` : `"9000:9000"` | suit le nouveau port de la Gateway |
| `Frontend/src/app/api.service.ts` | `http://localhost:9000` | le Frontend appelle la Gateway sur son nouveau port |
| `README.md` (racine) | API Gateway : `http://localhost:9000` | idem |
| `Frontend/src/app/maintenance/` (nouveau dossier) | page Maintenance complète (voir §14) | même organisation que la page Réservations (`Frontend/src/app/reservation/`) |
| `Frontend/src/app/app.component.ts` | la rubrique « Maintenance » affiche `<app-maintenance>` ; la rubrique choisie est gardée dans l'URL (`#maintenance`), y compris au retour de la page de connexion Keycloak | brancher la page, comme `<app-reservations>` |
| `Frontend/src/app/auth.service.ts` | si Keycloak (8180) ne répond pas, l'appli s'ouvre quand même (mode secours, sans jeton) ; le jeton Keycloak est renouvelé automatiquement avant son expiration | l'appli ne reste pas bloquée si Keycloak est arrêté. Keycloak lancé (sans Docker ou en Docker) : connexion obligatoire, comme prévu |

Sans `-Dgateway.security.enabled=false`, la sécurité de la Gateway fonctionne exactement comme avant.

## 14. Interface Angular (page Maintenance)

**Lancer** (backend et Keycloak déjà démarrés, voir §5.1) :
```powershell
cd Frontend
npm install
npm start
```
`npm install` seulement la première fois. Dans IntelliJ : configuration `6 - Frontend (interface)` (déjà incluse dans `StayEasy - tout lancer (local)`). Puis ouvrir **http://localhost:4200/#maintenance** : l'appli redirige vers la **page de connexion Keycloak** (http://localhost:8180), se connecter avec `tech` / `tech`, puis on revient sur la rubrique Maintenance. Le nom de l'utilisateur connecté et le bouton **Déconnexion** sont en bas du menu. Si Keycloak est arrêté, l'appli s'ouvre quand même, sans connexion.

**Règle d'architecture** : le frontend appelle **uniquement la Gateway** (`http://localhost:9000`), jamais un microservice directement ; chaque requête porte le jeton Keycloak (`Authorization: Bearer ...`, ajouté par `auth.interceptor.ts`).

L'interface est faite pour **le personnel de l'hôtel** : aucun détail technique à l'écran (pas d'URL, de code HTTP ni de nom de service). **2 pages séparées**, reliées par les 2 boutons en haut de la rubrique et par des boutons dans chaque page :

| Page | Adresse | Contenu | Boutons qui y mènent |
|---|---|---|---|
| **1. Vue d'ensemble** | `#maintenance` | présentation, « Comment ça marche » (3 étapes), chiffres clés (demandes par statut, temps moyen de réparation, urgences ouvertes, répartition par type) | bouton du haut ; « Vue d'ensemble » et « Revenir à la vue d'ensemble » sur la page Suivi |
| **2. Suivi des interventions** | `#maintenance/suivi` | tableau par statut : recherche et filtres, **glisser-déposer** une carte vers une autre colonne. Sur chaque carte : **Affecter** ouvre la liste des techniciens dans la carte (un clic = technicien affecté), puis **Démarrer** / **Terminer** ; **Fiche** ouvre le détail complet | bouton du haut (avec le nombre de demandes à traiter) ; « Suivi des interventions » dans l'en-tête ; les 4 chiffres par statut ; le gros bouton en bas ; « Voir dans le suivi » dans les messages |

L'adresse change à chaque page : le bouton **Retour** du navigateur et le rechargement (F5) gardent la bonne page.

**Fenêtres latérales** (sur les 2 pages, Échap pour fermer)

| Fenêtre | Contenu | Endpoints utilisés |
|---|---|---|
| Signaler un problème | chambre choisie dans la liste (ou identifiant saisi), type, priorité, client à prévenir ; encadré « Après l'envoi » | `GET /api/rooms`, `POST /api/maintenances` |
| Fiche d'une demande | frise (signalée → en cours → terminée), chambre et son état, affectation d'un technicien, actions (démarrer, terminer, modifier, annuler, supprimer), notifications reçues par le client | `GET /{id}/details`, `PATCH /assign`, `PATCH /status`, `PATCH /complete`, `PUT`, `DELETE`, `GET /api/notifications?userId=` |

Les chiffres clés utilisent `GET /api/maintenances/stats` et le tableau `GET /api/maintenances`. Les erreurs renvoyées par le backend s'affichent en message clair (ex. « Passage impossible de « Terminée » à « En attente » pour la demande #25 »).

**Fichiers** (`Frontend/src/app/maintenance/`)

| Fichier | Rôle |
|---|---|
| `maintenance.models.ts` | types TypeScript (même JSON que les DTO Java) et libellés en français |
| `maintenance.service.ts` | tous les appels HTTP vers la Gateway ; transforme les erreurs en messages clairs |
| `maintenance.component.*` | les 2 pages et leur navigation, le formulaire de signalement, la fiche d'une demande |
| `mt-icon.component.ts` | petites icônes SVG |
