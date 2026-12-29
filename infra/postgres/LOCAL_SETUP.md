# PostgreSQL local (sans Docker)

Installé avec `winget install PostgreSQL.PostgreSQL.16` : service Windows `postgresql-x64-16`, port 5432.

| Rôle | Mot de passe | Usage |
|---|---|---|
| `postgres` (superutilisateur) | choisi à l'installation | administration locale uniquement |
| `stayeasy` | `stayeasy` | utilisé par accommodation, reservation et facturation (valeurs par défaut de leurs `application.properties`) |

Bases créées (propriétaire `stayeasy`) : `accommodation_db`, `reservation_db`, `facturation_db`, `user_db`.

Recréer les bases si besoin :

```powershell
$env:PGPASSWORD = "<mot de passe postgres>"
& "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -h localhost -c "CREATE DATABASE accommodation_db OWNER stayeasy"
```

Valeurs de développement local uniquement : ne pas les réutiliser ailleurs.
