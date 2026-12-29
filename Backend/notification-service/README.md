# notification-service (MS6 — StayEasy)

Microservice **Notification** de la plateforme StayEasy : reçoit les événements métier (RabbitMQ), récupère les coordonnées et préférences du destinataire auprès du service **User (MS7)** via OpenFeign, conserve l'historique des notifications en base MySQL (`PENDING` → `SENT` / `FAILED`) et expose une API REST derrière l'API Gateway et Eureka.

## Configuration & Base de données

| Élément | Valeur |
|---|---|
| Service Eureka (`spring.application.name`) | `notification-service` |
| Port | `8086` |
| Base de données | MySQL local (XAMPP) — `notification_db` (`localhost:3306`, `root`, mot de passe vide) |
| Eureka Server | `http://localhost:8761/eureka` |
| API Gateway | `http://localhost:9000` (`/api/notifications/**` → `lb://notification-service`) |
| RabbitMQ local | `localhost:5672` (interface web : `http://localhost:15672`, `guest` / `guest`) |
| Swagger UI | `http://localhost:8086/swagger-ui.html` |

## Lancement en local (sans Docker)

### 1. Démarrer MySQL (XAMPP) et vérifier RabbitMQ
- Ouvrez **XAMPP Control Panel** et cliquez sur **Start** pour **MySQL** (port `3306`). La base `notification_db` est créée automatiquement au démarrage (`createDatabaseIfNotExist=true`).
- Vérifiez que le service Windows **RabbitMQ** est démarré (`http://localhost:15672`, identifiants `guest` / `guest`).

### 2. Démarrer Eureka Server (`8761`) puis API Gateway (`9000`)
Dans IntelliJ (avec JDK 17) ou en ligne de commande :
1. Lancez `EurekaApplication` (`infra/eureka-server`, port `8761`).
2. Lancez `GatewayApplication` (`infra/api-gateway`, port `9000`).

### 3. Démarrer `user-service` (`8087`) puis `notification-service` (`8086`)
Lancez `NotificationApplication` (`Backend/notification-service`, port `8086`).
- Vérifiez dans le dashboard Eureka (`http://localhost:8761`) que **`NOTIFICATION-SERVICE`** apparaît **`UP`**.
- Le destinataire est résolu via Eureka (`USER`). Le mock de développement est désactivé par défaut ; activez `USER_MOCK_FALLBACK=true` uniquement si vous souhaitez tester sans MS7.

## Endpoints REST (via Gateway `http://localhost:9000`)

| Méthode | Chemin | Description |
|---|---|---|
| `GET` | `/api/notifications` | Lister les notifications (`?userId=` ou `?recipientId=` optionnel) |
| `GET` | `/api/notifications/{id}` | Consulter une notification |
| `GET` | `/api/notifications/recipient/{userId}` | Récupérer le destinataire depuis MS7 via OpenFeign |
| `POST` | `/api/notifications/send` | Scénario OpenFeign : lire email/préférences MS7, persister (`PENDING`) et envoyer (`SENT`) |
| `PATCH` | `/api/notifications/{id}/read` | Marquer comme lue |
| `POST` | `/api/notifications/{id}/retry` | Relancer une notification en échec |

## Événements RabbitMQ consommés

- **Exchange** : `stayeasy.events` (`topic`)
- **Queue** : `notification.queue`
- **Routing keys** : `reservation.requested`, `reservation.confirmed`, `reservation.cancelled`, `invoice.paid`, `payment.completed`, `maintenance.completed`, `colocation.joined`, `user.registered`
- **Déduplication** : contrainte unique `(event_id, recipient_id, channel)`
- **Reprises bornées** : 3 tentatives (1 s, 2 s), puis le message part dans la file d'erreur `notification.dlq` (exchange `notification.dlx`) au lieu d'être relivré en boucle

## Eureka : quels services doivent apparaître ?

Eureka n'affiche **que les services démarrés** qui se sont enregistrés ; il n'affiche pas les « relations ». Pour voir les services liés à Notification, lancez-les aussi :

| Nom dans Eureka | Port | Lien avec Notification |
|---|---|---|
| `NOTIFICATION-SERVICE` | 8086 | ce service |
| `USER` | 8087 | OpenFeign (`lb://user`) : email et préférences du destinataire |
| `RESERVATION` | 8082 | RabbitMQ : `reservation.requested`, `reservation.confirmed`, `reservation.cancelled` |
| `FACTURATION` | 8085 | RabbitMQ : `invoice.paid` |
| `MAINTENANCE` | 8083 | RabbitMQ : `maintenance.completed` |
| `COLOCATION` | 8084 | RabbitMQ : `colocation.joined` |
| `API-GATEWAY` | 9000 | route `/api/notifications/**` |

## Tester les 2 scénarios (via la Gateway)

### Scénario 1 — OpenFeign synchrone (`Notification` → `User` MS7)
```powershell
curl.exe -X POST http://localhost:9000/api/notifications/send `
  -H "Content-Type: application/json" `
  -d "{\"userId\":\"1\",\"type\":\"RESERVATION\",\"title\":\"Confirmation\",\"message\":\"Votre séjour est confirmé.\"}"
```
Vérifier la liste via la Gateway :
```powershell
curl.exe http://localhost:9000/api/notifications
```

### Scénario 2 — RabbitMQ asynchrone (`stayeasy.events` → `notification.queue`)
Dans l'interface RabbitMQ (`http://localhost:15672`), onglet **Exchanges** → `stayeasy.events` → **Publish message** :
- **Routing key** : `reservation.confirmed`
- **Payload** :
```json
{
  "eventId": "evt-demo-001",
  "userId": "1",
  "reservationId": 101
}
```
Vérifier ensuite que la notification est enregistrée en statut `SENT` :
```powershell
curl.exe http://localhost:9000/api/notifications
```
*(Republier le même message avec `eventId: "evt-demo-001"` est ignoré grâce à la déduplication.)*

## Tests automatisés
```powershell
mvn test
```

## Destinataires par rôle

Un événement produit **une notification par destinataire**, avec un message adapté au rôle :

| Événement | Voyageur (`guestId`/`userId`) | Propriétaire (`ownerId`) | Technicien (`technicianId`) |
|---|---|---|---|
| `reservation.requested` | Réservation enregistrée | Nouvelle demande de réservation | — |
| `reservation.confirmed` | Réservation confirmée | Nouvelle réservation | — |
| `reservation.cancelled` | Réservation annulée | Dates de nouveau disponibles | — |
| `payment.completed` / `invoice.paid` | Paiement confirmé | Paiement encaissé | — |
| `maintenance.created` | Signalement enregistré (`reportedBy`) | Incident déclaré | Nouvel incident à traiter |
| `maintenance.assigned` | — | Technicien attribué | Intervention assignée |
| `maintenance.completed` | Intervention terminée | Chambre de nouveau disponible | Intervention clôturée |
| `colocation.joined` | Colocation rejointe | Nouveau colocataire | — |

Les appels API via la Gateway exigent un jeton Keycloak valide. `GET /api/notifications` ne renvoie que les notifications de l'utilisateur du jeton
(`sub` ou `preferred_username`). `PATCH /{id}/read` et `POST /{id}/retry` renvoient **403** sur la notification
d'un autre utilisateur. Au démarrage, un scénario de démonstration est créé pour `voyageur`, `proprio` et `tech`
(`notification.demo-data.enabled=false` pour le désactiver).

## Envoi des emails

Par défaut l'envoi est **simulé** (`APP_MAIL_ENABLED=false`) : la notification est enregistrée, aucun email ne part.
Pour un envoi réel, copier `.env.example` en `.env` à la racine du projet (fichier jamais envoyé sur GitHub), remplir
`MAIL_USERNAME`, `MAIL_PASSWORD` (mot de passe d'application Google) et `MAIL_FROM`, mettre `APP_MAIL_ENABLED=true`, puis redémarrer.
`APP_MAIL_TEST_RECIPIENT` redirige tous les emails vers une seule adresse, pratique pour une démonstration.
Si l'envoi échoue, la notification passe à `FAILED` avec la raison, et peut être relancée.
