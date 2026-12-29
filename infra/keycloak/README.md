# Keycloak dans StayEasy

Mise en place du cours « Sécurisation de l'architecture microservices avec Keycloak ».

| Cours | StayEasy |
|---|---|
| Realm | `stayeasy` |
| Client | `apiGateway` (Client authentication, Service accounts, Standard flow et Direct access grants : ON) |
| Rôles du client | `VOYAGEUR_ETUDIANT`, `PROPRIETAIRE`, `EQUIPE_TECHNIQUE`, `ADMIN` |
| Rôles dans le jeton | `resource_access.apiGateway.roles` |
| Gateway | vérifie la signature (JWKS), l'émetteur et l'expiration, puis applique les règles par rôle (`SecurityConfig.java`) |
| 2e contrôle | Facturation, Colocation et User revérifient le jeton |

## Démarrer (sans Docker)

Télécharger **Keycloak 26.8.4** (https://www.keycloak.org/downloads) et le dézipper dans `%USERPROFILE%\keycloak\keycloak-26.8.4`, puis :

```powershell
.\infra\keycloak\demarrer-keycloak.cmd
```

Console : http://localhost:8180/admin (`admin` / `admin`), puis choisir le realm **stayeasy**. Keycloak doit tourner avant de se connecter au site.

## Rôles

| Rôle | Compte de démonstration | Ce qu'il peut faire |
|---|---|---|
| `VOYAGEUR_ETUDIANT` | voyageur@stayeasy.tn | consulter les hébergements, réserver, payer, rejoindre une colocation |
| `PROPRIETAIRE` | proprio@stayeasy.tn | gérer ses hébergements et chambres, confirmer, facturer, signaler une panne |
| `EQUIPE_TECHNIQUE` | tech@stayeasy.tn | voir les chambres, traiter la maintenance |
| `ADMIN` | admin@stayeasy.tn | tout consulter, changer le rôle ou le statut d'un compte |

Les mots de passe de ces comptes sont dans `stayeasy-realm.json`. Ils sont publics : à utiliser en local seulement.
Le rôle `ADMIN` ne se choisit pas à l'inscription ; il se donne dans la console : **Users** > le compte > **Role mapping** > **Assign role** > **Client roles** > `apiGateway ADMIN`.

## Connexion par la page Keycloak (Standard flow)

Ouvrir http://localhost:8180, se connecter : le site s'ouvre sur http://localhost:3000, déjà connecté.

1. 8180 ouvre `http://localhost:3000/?connexion=keycloak`, qui prépare `state` et PKCE.
2. Keycloak affiche la page de connexion du realm `stayeasy`, puis revient sur 3000 avec un `code`.
3. Le site envoie ce code à user-service (`POST /api/auth/keycloak`), qui l'échange contre le jeton.

La console d'administration reste sur http://localhost:8180/admin (realm `master`, compte `admin` seulement).

## Connexion par le formulaire du site

1. Le site envoie l'e-mail et le mot de passe à user-service (`POST /api/auth/login`).
2. user-service demande un jeton à Keycloak (`grant_type=password`, client `apiGateway`).
3. Le site envoie ce jeton à la Gateway : `Authorization: Bearer <jeton>`.

- **Inscription** : le compte est créé dans `user_db` et dans Keycloak. Seul Keycloak garde le mot de passe.
- **Anciens comptes** : ils sont créés dans Keycloak à leur première connexion, avec le même mot de passe.
- **Compte créé dans la console** : donner un e-mail, un mot de passe non temporaire et un rôle du client `apiGateway`.
- **`sub`** : c'est le numéro du compte StayEasy (attribut `stayeasy_id`), pour que les réservations et factures existantes restent liées.

## Tests

Importer `Documentation/Postman/StayEasy-Keycloak.postman_collection.json` et lancer les requêtes dans l'ordre (401, 200, 403).

## Hors développement local

Les secrets du fichier `stayeasy-realm.json` sont publics. Changez-les dans Keycloak et dans `KEYCLOAK_CLIENT_SECRET` et `KEYCLOAK_ADMIN_CLIENT_SECRET` (user-service).
