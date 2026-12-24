# Accommodation Service

Microservice Spring Boot pour gérer les hébergements et leurs chambres.

## Démarrage

Depuis la racine du dépôt, avec Docker Compose installé :

```powershell
docker compose up --build
```

Le service utilise PostgreSQL, RabbitMQ et Eureka. La suppression d'un hébergement vérifie également auprès du service Reservation qu'aucune réservation en cours ou à venir ne concerne ses chambres.

- API directe : `http://localhost:8088/api/accommodations`
- Swagger : `http://localhost:8088/swagger-ui/index.html`
- API via la gateway : `http://localhost:9000/api/accommodations`

## CRUD depuis le frontend

Dans StayEasy, ouvrez **Hébergements** pour créer, consulter, modifier et supprimer les logements. Ouvrez **Chambres** pour gérer les chambres associées; chaque chambre doit être liée à un hébergement existant.

Les écritures (`POST`, `PUT`, `DELETE`) nécessitent un jeton valide avec le rôle `PROPRIETAIRE`. L'inscription crée un compte `VOYAGEUR_ETUDIANT`; un administrateur doit lui attribuer le rôle propriétaire avant que les boutons CRUD soient disponibles. Les lectures nécessitent également une connexion.

Le formulaire d'hébergement envoie `name`, `address`, `city`, `type`, `maxCapacity`, `pricePerNight`, `ownerId`, ainsi que `description` et `status`. Les champs requis sont le nom, l'adresse, la ville, le type, le propriétaire, une capacité strictement positive et un prix strictement supérieur à zéro.

Les chambres utilisent les routes `GET/POST /api/rooms`, `PUT/DELETE /api/rooms/{id}`. Une chambre requiert `number`, `type`, `capacity`, `price`, `status` et `accommodationId`. Les statuts disponibles sont `DISPONIBLE`, `OCCUPEE`, `EN_MAINTENANCE`, `HORS_SERVICE` et `PARTAGEE`.

La suppression d'un hébergement ou d'une chambre est refusée (`409`) si une réservation à venir la concerne. Le service Reservation doit être disponible pour effectuer cette vérification (`503` sinon).

Pour compiler et vérifier le service :

```powershell
mvn -f Backend\accommodation-service\pom.xml verify
mvn -f Backend\reservation-service\pom.xml verify
```
