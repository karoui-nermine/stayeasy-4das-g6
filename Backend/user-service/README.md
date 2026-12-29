# User service roles

Passwords, roles and tokens are managed by Keycloak (see `infra/keycloak/README.md`); start it before signing in.

The public registration endpoint assigns `VOYAGEUR_ETUDIANT` by default. Privileged roles must not be selectable during public registration; an administrator provisions `PROPRIETAIRE` and `EQUIPE_TECHNIQUE` accounts.

## Application access

- `VOYAGEUR_ETUDIANT`: browse accommodations, create and follow reservations, view invoices, notifications, and colocation.
- `PROPRIETAIRE`: manage accommodations and rooms, manage reservations, view invoices and notifications, and access maintenance.
- `EQUIPE_TECHNIQUE`: view room operational status and follow maintenance interventions; room and accommodation editing remains unavailable.

The Gateway enforces these role groups for reservations, invoices, colocation, maintenance, and accommodation/room writes. The frontend hides inaccessible sections and repeats the checks for navigation.

## Local demo accounts

For local development only, create a proprietor and a technician with strong random passwords:

```powershell
$env:CREATE_DEMO_ACCOUNTS = 'true'
npm run demo:accounts
Remove-Item Env:CREATE_DEMO_ACCOUNTS
```

Set `DB_URL` first if the local PostgreSQL database is not `postgresql://stayeasy:stayeasy@localhost:5432/user_db`. The script refuses to run in production, will not overwrite existing emails, and prints each password only once. Do not commit or share the generated passwords publicly.
