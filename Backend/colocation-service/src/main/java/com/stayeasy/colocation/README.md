# Colocation Service – StayEasy

## 1. Présentation

Le microservice Colocation est chargé de gérer les séjours partagés de la plateforme StayEasy.

Il permet de créer des séjours, consulter les séjours disponibles, gérer les participants et permettre aux utilisateurs de rejoindre un séjour.

Il communique avec les autres microservices à travers deux mécanismes :
- **OpenFeign** pour la communication synchrone avec Accommodation.
- **RabbitMQ** pour la communication asynchrone avec Notification.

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

1. Un utilisateur rejoint un séjour partagé.
2. Colocation enregistre le participant.
3. `EventPublisher` publie l'événement `colocation.joined`.
4. RabbitMQ reçoit et route le message.
5. Notification consomme l'événement.
6. Une notification est créée et enregistrée dans MySQL.

### Exemple de message publié

```json
{
  "userId": "user-test-03",
  "sharedStayId": 1,
  "title": "Sejour test OpenFeign"
}
```

### Validation

Requête exécutée :

```powershell
$body = @{ userId = "user-test-03" } | ConvertTo-Json

Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8084/api/v1/shared-stays/1/join" `
  -ContentType "application/json" `
  -Body $body
```

Résultat : le nombre de participants est passé de 1 à 2.

Notification obtenue dans le microservice Notification :

```text
userId  : user-test-03
type    : COLOCATION
title   : Colocation rejointe
channel : IN_APP
status  : SENT
```

**Résultat : VALIDÉ**

La publication et le traitement de l'événement RabbitMQ fonctionnent.

## 6. Endpoints REST

Les endpoints principaux du microservice Colocation comprennent :

| Méthode | Endpoint | Description |
|---|---|---|
| GET | `/api/v1/shared-stays` | Consulter les séjours |
| POST | `/api/v1/shared-stays` | Créer un séjour |
| POST | `/api/v1/shared-stays/{id}/join` | Rejoindre un séjour |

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

Les composants suivants ont été vérifiés :
- MySQL : UP
- Eureka Discovery Client : UP
- RabbitMQ : UP

## 8. Conclusion

Le microservice Colocation a été testé avec succès.

Les deux mécanismes de communication ont été validés :

- OpenFeign : communication synchrone avec Accommodation.
- RabbitMQ : communication asynchrone avec Notification.

Le microservice est opérationnel et intégré dans l'architecture distribuée de StayEasy.