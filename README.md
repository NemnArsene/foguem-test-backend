# Orderly API (`foguem-test-backend`)

API REST Spring Boot 3.4+ / PostgreSQL 16 pour la gestion d'un catalogue de produits, de paniers et de commandes avec gestion transactionnelle du stock, authentification JWT et exports Excel/PDF.

## Correspondance avec le sujet

- **Rôles** : `CLIENT` correspond au rôle `USER` du sujet ; `ADMIN` correspond au rôle administrateur.
- **Statuts de commande** (stockés en base sous forme d'entiers) :
  - `200` → `PENDING` (`EN_ATTENTE`)
  - `300` → `PAID` (`PAYEE`)
  - `400` → `CANCELLED` (`ANNULEE`)

## Choix techniques principaux

- **Sécurité deny-by-default** : toute route exige un JWT valide sauf la liste blanche (`POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /api/v1/products/**`, Swagger UI, `/actuator/health`). Permissions centralisées dans `RolePermissions` (`Resource` × `Action` : `VIEW`, `CREATE`, `UPDATE`, `DELETE`, `EXPORT`) et vérifiées par `@PreAuthorize`.
- **Gestion du stock transactionnelle** : `OrderService.placeOrder` verrouille les produits avec `PESSIMISTIC_WRITE` triés par `id` (prévention des interblocages), vérifie tout le stock avant modification, calcule le total côté serveur et décrémente dans une seule transaction. L'annulation restitue le stock dans une transaction atomique et empêche la double restitution.
- **Soft delete & audit** : `@SQLDelete` + `@SQLRestriction("deleted_at IS NULL")` sur toutes les entités, index uniques partiels en PostgreSQL (`V1__init.sql`), instantané `productName` et `unitPrice` sur `OrderItem`.
- **Logs structurés** : SLF4J + Logback avec nom du service (`[orderly-api]`), `correlationId` (MDC + en-têtes `X-Correlation-Id` / `X-Request-Id`), format lisible en `dev`, JSON structuré (`logstash`) en `prod`.

## Variables d'environnement

Copier `.env.example` vers `.env` :

- `DB_URL` : URL JDBC PostgreSQL (ex. `jdbc:postgresql://localhost:5432/orderly`)
- `DB_USERNAME` / `DB_PASSWORD` : identifiants PostgreSQL
- `JWT_SECRET` : secret HMAC ≥ 32 caractères (256 bits) — générable aléatoirement via `.\scripts\generate-jwt-secret.ps1` (ne pas le générer en mémoire au démarrage afin de ne pas invalider les sessions à chaque redémarrage)
- `JWT_EXPIRATION_MINUTES` : durée de validité du jeton (défaut `120`)
- `APP_CORS_ALLOWED_ORIGINS` : origines autorisées (ex. `http://localhost:3000`)
- `ADMIN_EMAIL` / `ADMIN_PASSWORD` : compte administrateur créé automatiquement au démarrage s'il n'existe pas
- `CLOUDINARY_URL` : URL Cloudinary au format `cloudinary://<api_key>:<api_secret>@<cloud_name>` pour l'upload des images produits (ou `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`)
- `CLOUDINARY_FOLDER` : dossier cible sur Cloudinary (défaut `orderly/products`)

## Lancement

### Avec Docker Compose

```bash
docker compose up --build
```

Services démarrés :
- PostgreSQL 16 sur le port `5432`
- API Spring Boot (`/api/v1`) sur le port `8080`
- Swagger UI : `http://localhost:8080/api/v1/swagger-ui.html` (spec OpenAPI : `/api/v1/api-docs`)

### En local sans Docker API

1. Copier `.env.example` vers `.env` et adapter les valeurs (PostgreSQL, `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`) :

```powershell
Copy-Item .env.example .env
```

2. Créer la base dédiée dans votre instance PostgreSQL :

```sql
CREATE USER orderly_app WITH PASSWORD 'change-me';
CREATE DATABASE orderly OWNER orderly_app;
```

3. Puis lancer (Spring Boot charge automatiquement `.env` grâce à `spring.config.import`) :

```bash
./mvnw spring-boot:run
```

## Scripts (autorisations, admin & mocks)

Voir [`scripts/README.md`](scripts/README.md) :
- `.\scripts\check-authorizations.ps1` : vérifie la cohérence entre contrôleurs, `RolePermissions` et tables `authorizations` / `role_authorizations`.
- `.\scripts\seed-authorizations.ps1` : insère/synchronise les autorisations et associations de rôles en base (avec confirmation `[y/n]`).
- `.\scripts\seed-admin.ps1` : crée ou met à jour un compte `ADMIN` avec mot de passe BCrypt (`-Email`, `-Password`, ou via `.env`).
- `.\scripts\seed-mock-data.ps1` : insère des clients, produits et commandes de démonstration.
- `.\scripts\start.ps1` : exécute `check-authorizations` avant de démarrer l'API.

## Comptes de démonstration

| Rôle | Email | Mot de passe | Origine |
|---|---|---|---|
| `ADMIN` | `admin@orderly.local` | Valeur de `ADMIN_PASSWORD` dans `.env` (défaut `.env.example` : `change-me`, modifiable via `seed-admin`) | `AdminSeeder` / `scripts/seed-admin.ps1` |
| `CLIENT` | `alice@orderly.local` | `Client123!` | `scripts/seed-mock-data.ps1` |
| `CLIENT` | `bob@orderly.local` | `Client123!` | `scripts/seed-mock-data.ps1` |

## Tests & CI

```bash
./mvnw test
```

- Tests unitaires (`OrderServiceTest`, `OrderStatusTest`, `CloudinaryServiceTest`) : logique commande, stock insuffisant, annulation/restitution, transitions de statut, contrôle d'accès, signature/validation Cloudinary.
- Tests d'intégration (`OrderFlowIntegrationTest`, `SecurityEndpointsTest`, `ScriptRunnerServiceIntegrationTest` via Testcontainers PostgreSQL + MockMvc) : cycle complet inscription → commande → annulation, commandes concurrentes, vérification deny-by-default et scripts d'autorisations/mocks/admin.
- **GitHub Actions CI** : [`.github/workflows/ci.yml`](.github/workflows/ci.yml) exécute `./mvnw -B test` à chaque `push` / `pull_request` sur `main`.
- **Keep-alive Render (anti-mise en veille)** :
  - L'API expose `GET /api/v1/health` (public) et embarque `KeepAliveScheduler` (actif dès que `RENDER_EXTERNAL_URL` ou `APP_KEEP_ALIVE_URL` est défini) qui envoie un ping toutes les 10 minutes.
  - [`.github/workflows/keep-alive.yml`](.github/workflows/keep-alive.yml) exécute un ping externe toutes les 10 minutes dès que la variable GitHub Actions `RENDER_HEALTH_URL` (ex. `https://<service>.onrender.com/api/v1/health`) est renseignée dans *Settings → Secrets and variables → Actions → Variables*.

## Périmètre non implémenté (volontaire)

- Pas de refresh token (le jeton expire après 2 h conformément à la demande de redirection vers la connexion).
- Pas de rate limiting sur `/auth/login` et `/auth/register`.
