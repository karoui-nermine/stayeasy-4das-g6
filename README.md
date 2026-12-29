# Reservation Service — StayEasy

Microservice Spring Boot qui gère les réservations de chambres : création, consultation, modification, confirmation, annulation et suppression.

Intégration des microservices : mohamedkhouni95

## Sommaire
0. [Paiement en ligne](#paiement-en-ligne)
1. [Informations générales](#informations-générales)
2. [Prérequis](#prérequis)
3. [Lancer le service](#lancer-le-service)
4. [Configuration (`application.properties`)](#configuration-applicationproperties)
5. [Structure du code](#structure-du-code)
6. [API REST](#api-rest)
   - [Création d'une réservation](#création-dune-réservation)
7. [Communication avec les autres services](#communication-avec-les-autres-services)
   - [Synchrone (OpenFeign) : vérifier la chambre](#synchrone-openfeign--vérifier-la-chambre)
   - [Asynchrone (RabbitMQ) : notifier](#asynchrone-rabbitmq--notifier)
8. [Route dans la Gateway](#route-dans-la-gateway)
9. [Tests](#tests)
   - [1. Le service est dans Eureka](#1-le-service-est-dans-eureka)
   - [2. Direct, puis via la Gateway](#2-direct-puis-via-la-gateway)
   - [3. CRUD complet (Postman)](#3-crud-complet-postman)
   - [4. Feign (synchrone)](#4-feign-synchrone)
   - [5. RabbitMQ (asynchrone)](#5-rabbitmq-asynchrone)
10. [Problèmes fréquents](#problèmes-fréquents)

---

## Paiement en ligne
À faire à la racine du projet, dans PowerShell, après chaque `git pull` :
```powershell
docker compose up -d --build
```
Sans `--build`, Docker garde l'ancienne version du site et des services.

- **Sans clé Mollie (rien à configurer)** : le bouton « Payer » ouvre une page « Paiement simulé ». Payer ou annuler fonctionne, aucun argent n'est débité.
- **Avec la vraie page de test Mollie** : les clés ne sont jamais sur GitHub, chacun met la sienne.
  1. Créer un compte sur https://www.mollie.com et copier sa clé de test (elle commence par `test_`).
  2. Si le fichier `.env` n'existe pas : `Copy-Item .env.example .env`
  3. Dans `.env`, remplir `MOLLIE_API_KEY=` et laisser `PAYMENT_MOCK=` vide. Dans un ancien `.env`, effacer la valeur `true`.
  4. Relancer la commande ci-dessus. Sur la page Mollie, choisir « Paid » puis revenir au site.

Ne jamais enregistrer `.env` dans Git. Pour voir le mode utilisé : `docker compose logs facturation-service | Select-String "Paiement en ligne"`

## Informations générales
| Élément | Valeur |
|---|---|
| Dossier | `Backend/reservation-service` |
| Package | `com.stayeasy.reservation` |
| Technologies | Spring Boot 3.2.5, Java 17, Spring Data JPA, Validation, Lombok, Swagger (OpenAPI) |
| Port | **8082** |
| Nom dans Eureka | `RESERVATION` |
| Base de données | PostgreSQL |
| Chemin de base | `/api/reservations` |
| Accès via la Gateway | `http://localhost:9000/api/reservations` |
| Swagger | http://localhost:8082/swagger-ui/index.html |

## Prérequis
- Java 17 (`java -version`)
- Maven 3.9+ (`mvn -version`)
- PostgreSQL démarré, avec la base et l'utilisateur configurés dans `application.properties`
- Eureka démarré sur http://localhost:8761
- RabbitMQ démarré (http://localhost:15672) si le service publie des événements

Sous Windows, si `mvn` n'est pas reconnu dans un terminal (à refaire dans chaque nouveau terminal) :
```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:Path += ";C:\maven\apache-maven-3.10.2\bin"
```

## Lancer le service
```powershell
cd Backend/reservation-service
mvn spring-boot:run
```
Attendre la ligne `Started ReservationApplication in ... seconds`, puis vérifier :
```powershell
curl http://localhost:8082/api/reservations
```
Réponse attendue : `[]` si la base est vide. Arrêter le service avec `Ctrl+C`.

Ordre global de démarrage : Eureka, PostgreSQL, RabbitMQ, services métier (dont Reservation), puis la Gateway (9000) et le frontend (4300).

## Configuration (`application.properties`)
```properties
spring.application.name=reservation
server.port=8082

# PostgreSQL (adapter à la base locale)
spring.datasource.url=jdbc:postgresql://localhost:5432/<nom_base>
spring.datasource.username=<utilisateur>
spring.datasource.password=<mot_de_passe>
spring.jpa.hibernate.ddl-auto=update

# Eureka
eureka.client.service-url.defaultZone=http://localhost:8761/eureka
eureka.instance.prefer-ip-address=true

# RabbitMQ (si utilisé)
spring.rabbitmq.host=localhost
spring.rabbitmq.port=5672
spring.rabbitmq.username=guest
spring.rabbitmq.password=guest
```
Le nom `spring.application.name` détermine le nom affiché dans Eureka (en majuscules). La Gateway l'utilise dans `lb://RESERVATION`.

## Structure du code
```
com.stayeasy.reservation
├── client/       clients Feign vers les autres services
├── config/       configuration (RabbitMQ, OpenAPI)
├── controller/   ReservationController
├── dto/          ReservationRequest, ReservationUpdateRequest, ReservationResponse
├── entity/       entité Reservation
├── exception/    exceptions métier + GlobalExceptionHandler
├── listener/     consommateurs RabbitMQ
├── mapper/       conversion entité <-> DTO
├── repository/   ReservationRepository (Spring Data JPA)
├── service/      ReservationService (logique métier)
└── ReservationApplication.java
```

## API REST
| Méthode | Chemin | Description | Réponse |
|---|---|---|---|
| GET | `/api/reservations` | Liste des réservations | 200 |
| GET | `/api/reservations/{id}` | Une réservation | 200 |
| GET | `/api/reservations/user/{userId}` | Réservations d'un utilisateur | 200 |
| GET | `/api/reservations/upcoming?roomIds=1&roomIds=2` | Indique si une chambre a une réservation en cours ou à venir | 200 |
| POST | `/api/reservations` | Créer une réservation | 201 |
| PUT | `/api/reservations/{id}` | Modifier une réservation | 200 |
| PATCH | `/api/reservations/{id}/confirm` | Confirmer | 200 |
| PATCH | `/api/reservations/{id}/cancel` | Annuler | 200 |
| DELETE | `/api/reservations/{id}` | Supprimer | 204 |

### Création d'une réservation
```
POST http://localhost:9000/api/reservations
Content-Type: application/json
```
```json
{
  "roomId": 1,
  "guestId": "user-123",
  "guestName": "Ahmed Ben Ali",
  "ownerId": "owner-456",
  "checkIn": "2026-12-20",
  "checkOut": "2026-12-25"
}
```
| Champ | Type | Obligatoire |
|---|---|---|
| `roomId` | Long | oui |
| `guestId` | String | oui |
| `guestName` | String | non |
| `ownerId` | String | non |
| `checkIn` | Date (`AAAA-MM-JJ`) | oui |
| `checkOut` | Date (`AAAA-MM-JJ`) | oui |

Un champ obligatoire manquant ou une date mal formée renvoie **400**. Recommandation : refuser une réservation dont `checkOut` n'est pas postérieure à `checkIn`.

## Communication avec les autres services

### Synchrone (OpenFeign) : vérifier la chambre
Avant d'enregistrer une réservation, Reservation interroge Accommodation pour vérifier que `roomId` existe.

Dépendances (`pom.xml`) :
```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-openfeign</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-loadbalancer</artifactId>
</dependency>
```
Classe principale : ajouter `@EnableFeignClients` à côté de `@SpringBootApplication`.

Client (package `client/`) :
```java
@FeignClient(name = "ACCOMMODATION")   // nom exact affiché dans Eureka
public interface RoomClient {
    @GetMapping("/api/rooms/{id}")      // chemin du contrôleur Accommodation
    RoomDto getRoom(@PathVariable("id") Long id);
}
```
Utilisation dans `ReservationService.create(...)` : `roomClient.getRoom(request.getRoomId());`

### Asynchrone (RabbitMQ) : notifier
À la création, à la confirmation et à l'annulation, Reservation publie un événement. Le service Notification le consomme.

Dépendance (`pom.xml`) :
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```
Événement :
```java
public record ReservationEvent(Long reservationId, Long roomId,
                               String guestId, String guestName,
                               String ownerId, String status) {}
```
Publication :
```java
rabbitTemplate.convertAndSend(QUEUE, new ReservationEvent(id, roomId, guestId, guestName, ownerId, "CREATED"));
```
Les statuts publiés correspondent à l'action : `CREATED`, `CONFIRMED`, `CANCELLED`.

## Route dans la Gateway
Dans `infra/api-gateway/src/main/resources/application.properties` :
```properties
spring.cloud.gateway.routes[0].id=reservation-service
spring.cloud.gateway.routes[0].uri=lb://RESERVATION
spring.cloud.gateway.routes[0].predicates[0]=Path=/api/reservations/**
```
Le nom après `lb://` doit être identique au nom affiché dans Eureka. Redémarrer la Gateway après toute modification.

## Tests

### 1. Le service est dans Eureka
Ouvrir http://localhost:8761 : `RESERVATION` doit apparaître avec le statut **UP**.

### 2. Direct, puis via la Gateway
```powershell
curl -i http://localhost:8082/api/reservations
curl -i http://localhost:9000/api/reservations
```
Les deux réponses doivent être identiques.

| Code via la Gateway | Signification |
|---|---|
| **200** | La route fonctionne |
| **404** | La route n'est pas chargée (Gateway lancée avec une ancienne config) |
| **503** | Reservation n'est pas dans Eureka, ou le nom `lb://...` est faux |
| **401 / 403** | La Gateway fonctionne, mais l'API exige un token Keycloak |

### 3. CRUD complet (Postman)
1. `POST /api/reservations` : **201**, noter l'`id`.
2. `GET /api/reservations` : la réservation apparaît.
3. `GET /api/reservations/{id}` : **200**.
4. `GET /api/reservations/user/user-123` : la réservation de cet utilisateur apparaît.
5. `PUT /api/reservations/{id}` : **200**, les valeurs sont modifiées.
6. `PATCH /api/reservations/{id}/confirm`, puis `/cancel` : le statut change.
7. `DELETE /api/reservations/{id}` : **204**, puis `GET` sur cet `id` ne la trouve plus.

### 4. Feign (synchrone)
1. Lancer Eureka, Accommodation et Reservation.
2. `POST` avec un `roomId` existant : **201**.
3. `POST` avec un `roomId` inexistant : une erreur claire est attendue.
4. Arrêter Accommodation, refaire un `POST` : une erreur apparaît. L'appel est bien synchrone.

### 5. RabbitMQ (asynchrone)
1. Démarrer RabbitMQ, Notification et Reservation.
2. `POST /api/reservations` : la console de Notification affiche l'événement, et la queue apparaît dans http://localhost:15672 (onglet *Queues*).
3. Arrêter Notification, faire 2 `POST` : la queue affiche **2 messages Ready**, et Reservation répond toujours **201**.
4. Relancer Notification : elle consomme les 2 messages. La communication est bien asynchrone.

## Problèmes fréquents
- **Maven refuse de lire le `pom.xml` (`must be unique ... duplicate declaration`) :** une dépendance est déclarée deux fois (par exemple `org.postgresql:postgresql`). En garder un seul bloc `<dependency>` ; PostgreSQL continue de fonctionner.
- **`mvn` n'est pas reconnu :** définir `JAVA_HOME` et `Path` dans le terminal (voir « Prérequis »).
- **Port 8082 déjà utilisé :** Reservation tourne déjà ailleurs (IntelliJ ou un autre terminal).
  ```powershell
  netstat -ano | findstr :8082
  taskkill /PID <pid> /F
  ```
- **Erreur de connexion à la base :** PostgreSQL n'est pas démarré, ou `spring.datasource.*` est incorrect.
- **`Connection refused` sur le port 5672 :** RabbitMQ n'est pas démarré.
- **Le service n'apparaît pas dans Eureka :** vérifier que Eureka est lancé avant, et que `eureka.client.service-url.defaultZone` est correct.
- **400 au `POST` :** un champ obligatoire manque, ou une date n'est pas au format `AAAA-MM-JJ`.
- **415 au `POST` :** ajouter l'en-tête `Content-Type: application/json`.
- **Le projet est dans OneDrive :** la synchronisation ralentit Maven (`target`). Idéalement, placer le projet hors de OneDrive.
