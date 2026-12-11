# Scripts utilitaires (`foguem-test-backend/scripts`)

Trois scripts autonomes sont fournis pour vérifier et initialiser la base PostgreSQL sans démarrer le serveur HTTP (ils utilisent `--spring.main.web-application-type=none`, donc aucun conflit avec le port `8080`).

## 1. Vérifier les autorisations (`check-authorizations`)

Scanne tous les contrôleurs `@RestController`, vérifie :
- qu'aucun endpoint protégé sous `/api/v1/**` n'est dépourvu de `@PreAuthorize`,
- que chaque permission `RESOURCE:ACTION` correspond aux enums `Resource` × `Action` et à `RolePermissions`,
- que les tables PostgreSQL `authorizations` et `role_authorizations` sont parfaitement synchronisées avec le code.

Retourne le code `1` si une autorisation ajoutée dans le code manque encore en base.

```powershell
.\scripts\check-authorizations.ps1
```

## 2. Insérer / synchroniser les autorisations (`seed-authorizations`)

Affiche la liste des nouvelles autorisations à ajouter dans `authorizations` et `role_authorizations`, puis **demande confirmation à l'utilisateur (`[y/n]`)** avant d'insérer en base :

```powershell
.\scripts\seed-authorizations.ps1
```

Pour automatiser sans confirmation (CI/CD) :

```powershell
.\scripts\seed-authorizations.ps1 -Yes
```

## 3. Insérer les données mocks (`seed-mock-data`)

Insère de manière idempotente des données de test réalistes :
- 2 comptes clients (`alice@orderly.local` et `bob@orderly.local`, mot de passe `Client123!`),
- 10 produits variés (incluant stock faible et rupture de stock),
- 3 commandes d'exemple (`PENDING`, `PAID`, `CANCELLED`).

```powershell
.\scripts\seed-mock-data.ps1
```

*(Sous Linux/macOS, utiliser les équivalents `.sh`.)*

## 4. Démarrer avec garde-fou (`start`)

Exécute d'abord `check-authorizations`, bloque le démarrage en cas de dérive, puis démarre l'API Spring Boot :

```powershell
.\scripts\start.ps1
```
