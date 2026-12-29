# Lancer StayEasy avec Docker

Chaque microservice a son `Dockerfile`. `docker-compose.yml` (à la racine) les lance tous ensemble.

| Service | Dockerfile | Port |
|---|---|---|
| eureka | `infra/eureka-server` | 8761 |
| api-gateway | `infra/api-gateway` | 9000 |
| accommodation-service | `Backend/accommodation-service` | 8088 |
| reservation-service | `Backend/reservation-service` | 8082 |
| maintenance-service | `Backend/maintenance-service` | 8083 |
| colocation-service | `Backend/colocation-service` | 8084 |
| facturation-service | `Backend/facturation-service` | 8085 |
| notification-service | `Backend/notification-service` | 8086 |
| user-service | `Backend/user-service` | 8087 |
| frontend | `Frontend` | 3000 |

Images officielles, sans Dockerfile : PostgreSQL 16, MySQL 8.4, RabbitMQ 3.13, Keycloak 26.8.4 (port 8180), Prometheus (9090), Grafana (3001).

## Ordre de démarrage

Chaque service a un contrôle de santé (`healthcheck`). Les bases, RabbitMQ, Eureka et Keycloak démarrent d'abord ; les microservices et la Gateway attendent qu'ils soient `healthy`, puis le site démarre. Les conteneurs se parlent sur le réseau privé du projet, par leur nom (`mysql`, `eureka`...).

## Surveillance

- **Grafana**, http://localhost:3001 : tableau de bord StayEasy (services en marche, requêtes, erreurs, mémoire, RabbitMQ, notifications).
- **Prometheus**, http://localhost:9090/alerts : alerte `ServiceArrete` après 30 secondes.

## Le plus simple (Windows)

Double-cliquer sur `infra/demarrer-docker.cmd` : il ouvre Docker Desktop, démarre tout, attend que ce soit prêt et ouvre le site.

## Commandes

À lancer dans le dossier `stayeasy-4das-g6`, avec Docker Desktop ouvert.

| But | Commande |
|---|---|
| Démarrer | `docker compose up -d` |
| Reconstruire après un changement de code | `docker compose up -d --build` |
| Voir l'état | `docker compose ps` |
| Lire les messages d'un service | `docker compose logs -f notification-service` |
| Arrêter (les données restent) | `docker compose down` |

`docker compose down -v` efface aussi toutes les données.

## À savoir

- Après une mise à jour de `docker-compose.yml`, si un conteneur ne trouve plus son réseau : `docker compose down`, puis `docker compose up -d --build`. Les données restent.
- Ne pas lancer les mêmes services dans IntelliJ en même temps : les ports sont les mêmes.
- Les bases de Docker sont séparées de celles de XAMPP et de PostgreSQL sur le PC : elles commencent vides.
- Si un port de base ou de RabbitMQ est déjà pris, changer `POSTGRES_PORT`, `MYSQL_PORT`, `RABBIT_AMQP_PORT` ou `RABBIT_UI_PORT` dans `.env`.
- Comptes de démonstration : voir `infra/keycloak/README.md`.
