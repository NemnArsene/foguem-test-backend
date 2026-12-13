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
- Pas d'envoi d'e-mail (confirmation de commande, réinitialisation de mot de passe).
- Pas de notifications persistantes (table `notifications` + endpoint dédié).
- Pas de pagination côté export : plafonné à `EXPORT_MAX_ROWS` (5000) lignes.

## Documentation associée

Documentation **projet** (à la racine du dossier parent, non versionnée en git) :

- `../docs/architecture.md` — vue d'ensemble + schémas Mermaid des deux dépôts
- `../docs/dashboard.md` — KPI et requêtes d'agrégation du dashboard
- `../docs/notifications.md` — toasts, bannières, alertes
- `../docs/pitch-15min.md` — script de présentation

---

## Analyse du projet — ce qui manque

> Bilan honnête, classé par axe. Chaque ligne est vérifiable dans le code.

### 🟢 Ce qui est déjà solide

- **Robustesse** : *deny-by-default* + `@PreAuthorize` par permission, verrou
  pessimiste `PESSIMISTIC_WRITE` trié par `id` (anti-deadlock), stock vérifié
  **avant** toute écriture dans une seule transaction, soft-delete avec
  `@SQLRestriction`, erreurs normalisées `ApiError`, healthcheck, keep-alive
  redondant, logs avec `correlationId`.
- **Maintenance** : migrations Flyway versionnées (jamais de `ddl-auto: update`),
  ADR dans `../docs/decisions/`, scripts d'autorisations synchronisés,
  tests unitaires **et** d'intégration (Testcontainers PostgreSQL), CI sur `main`.
- **Clarté** : README complet, DTO en `record` (les entités JPA ne sortent
  jamais), `BigDecimal` pour les montants.

### 🔴 À corriger en priorité

| # | Problème | Axe | Pourquoi c'est grave | Correction |
|---|---|---|---|---|
| 1 | **`check-authorizations` n'est pas exécuté en CI** : il tourne via `start.ps1` en local, mais `.github/workflows/ci.yml` ne lance que `./mvnw -B test` | **Robustesse / Maintenance** | rien n'empêche d'ajouter un `@PreAuthorize` avec une permission inexistante : l'endpoint devient injoignable et personne ne le voit avant la prod | ajouter une étape `./mvnw -B test -Dtest=ScriptRunnerServiceIntegrationTest` ou un profil `app.script=check-authorizations` |
| 2 | **Racine du projet obsolète** : `README.md`, `docker-compose.yml`, `.env.example` et `.github/workflows/ci.yml` décrivent encore **MongoDB**, `com.aplus.products` et des dossiers `backend/` / `frontend/` inexistants | **Clarté / Maintenance** | doc d'installation fausse + CI racine en échec permanent | supprimer ou réécrire les 4 fichiers racine ; supprimer aussi le dossier `backend/target/` laissé par une ancienne compilation |
| 3 | **La documentation n'est versionnée nulle part** : la racine n'est **pas** un dépôt git → `docs/` (architecture, dashboard, ADR, notifications) n'est suivi par aucun repository | **Maintenance** | perte possible, aucun historique | versionner `docs/` |
| 4 | **Index manquant sur `order_items.product_id`** : PostgreSQL n'indexe **pas** les clés étrangères, et `V1__init.sql` n'en crée que sur `order_id` | **Performance** | toute jointure `order_items → products` (dont `findRevenueByCategory`) et toute suppression de produit font un **seq scan** sur `order_items` | `CREATE INDEX idx_order_items_product_id ON order_items (product_id);` |
| 5 | **`findTopSellingProducts` limite en Java** : la requête renvoie *tous* les groupes de la fenêtre, `.limit(5)` s'applique ensuite — et le dashboard l'exécute **deux fois** (période courante + précédente) | **Performance** | sur une fenêtre de 90 jours avec beaucoup de références, on transfère des centaines de lignes pour n'en garder 5 | `LIMIT` côté SQL, ou agrégat + sous-requête |

### 🟡 Dette à planifier

| # | Problème | Axe | Correction |
|---|---|---|---|
| 6 | **Pas de rate limiting** sur `/auth/login` et `/auth/register` | **Robustesse** | filtre Spring (Bucket4j) ou protection au niveau du proxy |
| 7 | **Pas de refresh token** : expiration à 2 h = reconnexion forcée | **Robustesse** | table de refresh tokens révocables |
| 8 | **Aucun cache sur le dashboard** : ~10 agrégations SQL à chaque appel, sans cache ni parallélisation | **Performance** | `@Cacheable` (Caffeine) sur les KPI, ou exécution parallèle |
| 9 | **Pas d'analyse statique ni de couverture en CI** : `mvnw test` seul — pas de JaCoCo, SpotBugs, Checkstyle | **Maintenance** | `mvn verify` avec JaCoCo + seuil de couverture |
| 10 | **`change-me` en défaut dans `docker-compose.yml`** pour `POSTGRES_PASSWORD` / `JWT_SECRET` / `ADMIN_PASSWORD` | **Robustesse** | faire échouer le démarrage si la variable n'est pas fournie (pas de valeur par défaut) |
| 11 | **Pas de stratégie de sauvegarde PostgreSQL** documentée | **Robustesse** | cron `pg_dump` + rotation, ou snapshot managé chez l'hébergeur |
| 12 | **Pas de `CHANGELOG` ni de tags de version** | **Maintenance** | `git tag` + Keep a Changelog |

