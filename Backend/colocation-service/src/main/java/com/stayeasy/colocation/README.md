# Colocation Service – StayEasy

## 1. Présentation

Le microservice Colocation est chargé de gérer les séjours partagés de la plateforme StayEasy.

Il permet de créer des séjours, consulter les séjours disponibles, gérer les participants et permettre aux utilisateurs de rejoindre un séjour.

Il communique avec les autres microservices à travers deux mécanismes :
- **OpenFeign** pour la communication synchrone avec Accommodation et Reservation.
- **RabbitMQ** pour la communication asynchrone avec Notification et Facturation.

## 2. Technologies utilisées

| Technologie | Utilisation |
|---|---|
| Java | Langage de programmation |
| Spring Boot | Développement du microservice |
| Spring Data JPA | Persistance des données |
| MySQL | Base de données |
| Spring Cloud Netflix Eureka | Découverte des services |
| Spring Cloud OpenFeign | Communication synchrone |
| Spring AMQP | Intégration RabbitMQ |
| Maven | Gestion des dépendances et compilation |

## 3. Configuration du service

| Paramètre | Valeur |
|---|---|
| Nom du service | colocation |
| Port | 8084 |
| Base de données | colocation_db |
| Eureka Server | http://localhost:8761/eureka |
| RabbitMQ | localhost:5672 |
| Exchange | stayeasy.events |

Le service est enregistré auprès d'Eureka sous le nom `COLOCATION`.

## 4. Communication avec Accommodation – OpenFeign

### Objectif

Récupérer les informations d'un hébergement depuis le microservice Accommodation lors de la création d'un séjour partagé.

### Client OpenFeign

```java
@FeignClient(name = "accommodation")
public interface AccommodationClient {

    @GetMapping("/api/accommodations/{id}")
    AccommodationDto get(@PathVariable("id") Long id);
}
```

### Fonctionnement

1. Le client demande la création d'un séjour partagé.
2. Colocation reçoit la requête.
3. `SharedStayService` appelle `AccommodationClient`.
4. Eureka découvre le service Accommodation.
5. OpenFeign effectue l'appel HTTP.
6. Accommodation retourne les informations du logement.
7. Colocation poursuit la création du séjour.

### Validation

Appel effectué :

```powershell
Invoke-RestMethod http://localhost:8081/api/accommodations/1
```

Preuve observée dans les logs :

```text
[AccommodationClient#get]
---> GET http://accommodation/api/accommodations/1

[AccommodationClient#get]
<--- HTTP/1.1 200
```

**Résultat : VALIDÉ**

La communication synchrone entre Colocation et Accommodation fonctionne avec OpenFeign et Eureka.

## 5. Communication avec Notification – RabbitMQ

### Objectif

Publier un événement lorsqu'un utilisateur rejoint un séjour partagé afin que le microservice Notification puisse générer une notification.

### Configuration RabbitMQ

| Élément | Valeur |
|---|---|
| Exchange | stayeasy.events |
| Type | Topic |
| Routing key | colocation.joined |
| Queue destinataire | notification.queue |
| Format du message | JSON |

### Fonctionnement

1. Un voyageur soumet une demande avec `POST /api/v1/shared-stays/{id}/join-requests`.
2. L'organisateur approuve la demande avec `PATCH /api/v1/join-requests/{requestId}` et `{"decision":"APPROVE"}`.
3. Colocation ajoute le membre accepté et met à jour le nombre de participants dans une transaction.
4. Après l'approbation, `EventPublisher` publie l'événement `colocation.joined`.
5. RabbitMQ route le message vers `notification.queue`, que Notification consomme.
6. Notification crée une notification in-app pour le voyageur accepté.

### Événements publiés

Chaque message contient `eventId`, `sharedStayId`, `title`, et ses destinataires : `userId` (la personne concernée), `organizerId` (le créateur) et `memberIds` (les participants). Il est envoyé après l'enregistrement en base.

| Événement | Quand |
|---|---|
| `colocation.requested`, `.request-cancelled`, `.joined`, `.rejected`, `.left` | Demande de participation, retrait, acceptation, refus, départ |
| `colocation.updated`, `.closed`, `.cancelled` | Séjour modifié, clôturé, annulé |
| `colocation.activity-added`, `.activity-updated`, `.activity-deleted`, `.activity-joined`, `.activity-left` | Activités et inscriptions |
| `colocation.vote-added`, `.vote-updated`, `.vote-cast`, `.vote-closed`, `.vote-cancelled` | Votes |
| `colocation.reservation-requested`, `.reservation-confirmed`, `.reservation-cancelled`, `.billing-paid` | Réservation et facture du groupe |

## 5 bis. Réservation de groupe – OpenFeign avec Reservation

`ReservationClient` appelle `reservation` avec le jeton de l'organisateur : `POST /api/reservations` (réserver une chambre aux dates du séjour), `GET /api/reservations/{id}` (statut) et `PATCH /api/reservations/{id}/cancel`. Annuler le séjour annule aussi ses réservations. Si Reservation est arrêté, la réponse est 503.

## 5 ter. Facture de groupe – RabbitMQ avec Facturation

1. Colocation publie `group-billing.requested` (`reservationId`, `sharedStayId`, `organizerId`, `memberIds`) à la réservation, puis à chaque arrivée ou départ.
2. Facturation (file `facturation.group`) partage la facture en parts égales ; l'organisateur prend les centimes restants.
3. Facturation publie `group-billing.updated` (numéro, statut, total, parts) à chaque changement de la facture.
4. Colocation (file `colocation.queue`) enregistre le statut et les parts. Elle écoute aussi `reservation.confirmed` et `reservation.cancelled`.

L'organisateur paie la facture entière ; les parts indiquent ce que chaque participant lui rembourse.

## 6. Endpoints REST

Les endpoints principaux du microservice Colocation comprennent :

| Méthode | Endpoint | Description |
|---|---|---|
| GET | `/api/v1/shared-stays` | Lister les séjours ouverts avec filtres et pagination |
| GET | `/api/v1/shared-stays/mine` | Lister mes séjours |
| POST / PUT | `/api/v1/shared-stays[/{id}]` | Créer ou modifier un séjour |
| PATCH | `/api/v1/shared-stays/{id}/status` | Fermer ou annuler un séjour |
| POST | `/api/v1/shared-stays/{id}/join-requests` | Demander à rejoindre |
| GET / PATCH / DELETE | `/api/v1/shared-stays/{id}/join-requests`, `/api/v1/join-requests/{requestId}` | Consulter, décider ou annuler une demande |
| GET / DELETE | `/api/v1/shared-stays/{id}/members`, `/api/v1/shared-stays/{id}/membership` | Lister les membres ou quitter le groupe |
| GET / POST / PUT / DELETE | `/api/v1/activities` | Gérer les activités |
| GET / POST / DELETE | `/api/v1/activities/{id}/participants` | Gérer les inscriptions aux activités |
| GET / POST / PUT / PATCH / DELETE | `/api/v1/votes` | Gérer les votes et leurs statuts |
| PUT / GET | `/api/v1/votes/{id}/ballot`, `/api/v1/votes/{id}/results` | Voter et consulter les résultats |
| GET / POST | `/api/v1/shared-stays/{id}/reservations` | Voir ou créer la réservation du groupe |
| PATCH | `/api/v1/shared-stays/{id}/reservations/{reservationId}/cancel` | Annuler une réservation du groupe |
| POST | `/api/v1/matching/calculate` | Calculer un score de compatibilité |

Toutes les routes métier requièrent le JWT émis par Keycloak (realm `stayeasy`). Les identifiants utilisateur sont lus dans le jeton et ne sont pas acceptés dans les corps de requête.

### Rôles et autorisations

- `VOYAGEUR_ETUDIANT` peut consulter les séjours, demander à rejoindre un groupe et participer aux activités et aux votes. L’organisateur ne s’inscrit pas à ses propres activités.
- `PROPRIETAIRE` peut consulter les séjours et créer ou gérer les séjours dont il est l’organisateur. Lorsqu’il crée un séjour, l’hébergement doit lui appartenir.
- `EQUIPE_TECHNIQUE` n’a pas accès aux fonctions Colocation; ce rôle est destiné au service Maintenance.

Le service User reste responsable des comptes et de l’attribution des rôles. Colocation lit les rôles du JWT et applique les autorisations côté serveur; l’interface masque aussi les actions indisponibles selon le rôle.

## 7. Vérification du service

Vérification de l'état du microservice :

```powershell
Invoke-RestMethod http://localhost:8084/actuator/health
```

Le service doit retourner :

```json
{
  "status": "UP"
}
```

Le healthcheck doit être relancé avec MySQL, Eureka et RabbitMQ démarrés pour confirmer l'état d'exécution.

## 8. Conclusion

Les contrats backend sont implémentés. Les tests unitaires passent; le parcours complet avec Keycloak, Accommodation et RabbitMQ doit être rejoué dans l'environnement Docker avant de déclarer le service opérationnel.
