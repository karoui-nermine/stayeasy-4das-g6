# StayEasy

Plateforme de réservation de séjours et de colocation, en microservices (Spring Boot, Spring Cloud, Keycloak, Docker).

## Lancer le projet

Il faut seulement **Docker Desktop**. Dans ce dossier :

```powershell
docker compose up -d --build
```

Attendre que tous les services soient `healthy` (`docker compose ps`), puis ouvrir http://localhost:3000.
Sous Windows, on peut aussi double-cliquer sur `infra/demarrer-docker.cmd`.

Les réglages facultatifs (clé de test Mollie, e-mail, ports) sont expliqués dans `.env.example`, à copier sous le nom `.env`.
Plus de détails : [infra/DOCKER.md](infra/DOCKER.md).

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

## Adresses

| Quoi | Adresse |
|---|---|
| Site | http://localhost:3000 |
| API Gateway | http://localhost:9000 |
| **Swagger de tous les services** | http://localhost:9000/swagger-ui.html |
| Eureka | http://localhost:8761 |
| Keycloak (console) | http://localhost:8180/admin |
| RabbitMQ | http://localhost:15672 (ou `RABBIT_UI_PORT`) |
| Grafana | http://localhost:3001 |
| Prometheus | http://localhost:9090 |

## Microservices

| Service | Membre | Port | Base | Nom dans Eureka |
|---|---|---|---|---|
| Hébergement | Lina Kazdaghli | 8088 | PostgreSQL `accommodation_db` | `ACCOMMODATION` |
| Réservation | Nermine Karoui | 8082 | PostgreSQL `reservation_db` | `RESERVATION` |
| Maintenance | Isra Khlifi | 8083 | MySQL `maintenance_db` | `MAINTENANCE` |
| Colocation | Samar Masmoudi | 8084 | MySQL `colocation_db` | `COLOCATION` |
| Facturation | Mohamed Khouni | 8085 | PostgreSQL `facturation_db` | `FACTURATION` |
| Notification | Molka Kammoun | 8086 | MySQL `notification_db` | `NOTIFICATION-SERVICE` |
| **User (partagé)** | Équipe | 8087 | PostgreSQL `user_db` | `USER` |

Chaque service a son guide dans `Backend/<service>/README.md` (Colocation : dans son dossier `src`).

**Microservice partagé : User**, en Node.js, relié à Keycloak. Il crée les comptes, connecte les utilisateurs et donne aux autres services les noms, e-mails et préférences.

## Comptes de test

| Rôle | E-mail |
|---|---|
| Voyageur | `voyageur@stayeasy.tn` |
| Propriétaire | `proprio@stayeasy.tn` |
| Équipe technique | `tech@stayeasy.tn` |
| Administrateur | `admin@stayeasy.tn` |

Les mots de passe, publics et réservés au test en local, sont dans [stayeasy-realm.json](infra/keycloak/stayeasy-realm.json). Droits de chaque rôle : [infra/keycloak/README.md](infra/keycloak/README.md).

## Communication entre les services

- **Synchrone, OpenFeign** : le service est trouvé par son nom dans Eureka. S'il est arrêté, l'appelant répond **503** avec un message clair, ou continue sans l'information quand elle est facultative.
- **Asynchrone, RabbitMQ** : échange `stayeasy.events`. Si le destinataire est arrêté, le message attend dans sa file.

Architecture et scénarios : [Documentation/Diagrams/architecture-finale.md](Documentation/Diagrams/architecture-finale.md).

## Vérifier

| Quoi | Comment |
|---|---|
| 401, 403 et scénario complet | Postman : `Documentation/Postman/StayEasy-Soutenance.postman_collection.json` |
| Swagger avec jeton | `POST /api/auth/login` dans « Utilisateur », copier `accessToken`, bouton **Authorize** |
| Service arrêté | `docker compose stop accommodation-service`, réserver (503), puis `docker compose start accommodation-service` |
| Surveillance | Grafana : le service arrêté passe au rouge |
| Tests automatiques | GitHub Actions : `.github/workflows/ci-cd.yml` ; un tag `v*` publie aussi les images Docker |

## Écarts avec la conception de la validation 1

| Prévu | Réalisé | Ce que cela change |
|---|---|---|
| Accommodation sur le port 8081 | Port 8088 | Rien pour le front : il passe par la Gateway |
| Base H2 pour Accommodation, Reservation, Maintenance et Payment | PostgreSQL ou MySQL | Les données restent après un redémarrage |
| Service Payment, paiement simulé | Service Facturation, factures et paiement Mollie en mode test (simulation possible) | Vraie page de paiement, sans argent réel |
| Front en React | Front en Angular 17 | Un seul site pour tous les rôles |
| Notification : SMS et push | E-mail et message dans l'application | Moins de canaux, mais tous deux utilisés |
| Colocation : retours d'expérience | Retirés | Remplacés par la réservation et la facture du groupe |
| Rôles voyageur, propriétaire, technique | Rôle `ADMIN` ajouté | Gestion des comptes et des notifications |
| Pas de surveillance ni de CI/CD | Prometheus, Grafana, GitHub Actions | Pannes visibles, tests à chaque push |
