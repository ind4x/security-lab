# Compte rendu — Session 5 : TP de synthèse web sur OWASP Juice Shop

## Phase 1 : Installation et vérification

L'application OWASP Juice Shop a été installée localement depuis les sources dans le dossier `juice-shop` (exécution locale avec Node.js, sans conteneur).

Pour construire et lancer l'application la première fois :

```bash
cd juice-shop
npm run build
npm start
```

Pour la relancer par la suite :

```bash
cd juice-shop
npm start
```

- **URL locale :** `http://localhost:3000`
- **Score Board :** `http://localhost:3000/#/score-board`

## Phase 2 : Défi Login Admin

**Objectif :** se connecter au compte administrateur par injection SQL, sans utiliser son mot de passe légitime.

### Démarche et preuves

L'administrateur a laissé un commentaire sur le produit *Apple Juice*, ce qui permet d'identifier son adresse email : `admin@juice-sh.op`.

![Commentaire administrateur sur Apple Juice](./Pasted%20image%2020261129111609.png)

Nous utilisons ensuite une injection SQL sur le formulaire de connexion (`POST /rest/user/login`) pour contourner la vérification du mot de passe :
- **Email :** `admin@juice-sh.op'--`
- **Mot de passe :** n'importe quelle valeur non vide (par exemple `test`)

![Connexion administrateur via injection SQL](./Screenshot%20From%202026-11-29%2011-13-10.png)

### Analyse (« ce qui s'est passé »)

1. **Entrée contrôlée et insertion dans la requête SQL :**
   L'entrée contrôlée est le champ `email` (`req.body.email`), concaténé directement entre apostrophes dans la requête SQL brute de `juice-shop/routes/login.ts:34` :

```ts
models.sequelize.query(
  `SELECT * FROM Users WHERE email = '${req.body.email || ''}' AND password = '${security.hash(req.body.password || '')}' AND deletedAt IS NULL`,
  { model: UserModel, plain: true }
)
```

2. **Partie de la requête non évaluée et raison :**
   Après injection de `admin@juice-sh.op'--`, la requête devient :
   ```sql
   SELECT * FROM Users WHERE email = 'admin@juice-sh.op'--' AND password = '...' AND deletedAt IS NULL
   ```
   L'apostrophe ferme la chaîne de caractères et `--` commente toute la fin de la requête. La clause `AND password = '...' AND deletedAt IS NULL` n'est donc plus évaluée par SQLite.

3. **Pourquoi le hachage du mot de passe ne corrige-t-il pas cette vulnérabilité ?**
   Parce que la condition sur le mot de passe (`AND password = ...`) est commentée avant même d'être évaluée : aucun mot de passe (haché ou non) n'est vérifié par la base de données.

4. **Cas d'une condition toujours vraie (`' OR 1=1--`) et risque de non-reproductibilité :**
   Avec une condition toujours vraie, SQLite retourne les lignes de la table `Users` dans leur ordre de stockage et `{ plain: true }` ne garde que la première ligne, qui correspond ici à l'administrateur (premier utilisateur créé lors du *seeding*). Cette méthode n'est pas reproductible de manière fiable si l'ordre d'insertion change ou si l'administrateur n'est pas la première entrée de la table.

5. **Test fonctionnel de non-régression :**
   Vérifier qu'après correction, une tentative avec des identifiants légitimes valides retourne `200 OK` et ouvre bien la session de l'utilisateur, tandis que `admin@juice-sh.op'--` retourne `401 Unauthorized`.

## Phase 3 : Défi Login Bender

**Objectif :** exploiter la même injection SQL pour cibler précisément le compte de Bender.

### Démarche et preuves

En explorant les commentaires des produits sur Juice Shop, on relève que les adresses email suivent le format `prenom@juice-sh.op`. On en déduit l'adresse probable `bender@juice-sh.op` (en testant la casse si nécessaire) et on applique la même technique de commentaire SQL :
- **Email :** `bender@juice-sh.op'--`
- **Mot de passe :** n'importe quelle valeur non vide (par exemple `test`)

La connexion réussit bien sur le compte `bender@juice-sh.op` :

![Connexion au compte Bender via injection SQL](./Pasted%20image%2020261129113514.png)

### Analyse (« ce qui s'est passé »)

1. **Pourquoi une entrée générique (`' OR 1=1--`) ne prouve-t-elle pas le ciblage ?**
   Une condition toujours vraie sélectionne simplement la première ligne retournée par la table `Users` (souvent l'administrateur), sans filtrer sur un utilisateur particulier. Pour cibler Bender, il faut conserver une condition explicite sur son adresse email.

2. **Requête reconstituée et condition active :**
   ```sql
   SELECT * FROM Users WHERE email = 'bender@juice-sh.op'--' AND password = '...' AND deletedAt IS NULL
   ```
   La condition qui reste active est `email = 'bender@juice-sh.op'`, tandis que `AND password = '...' AND deletedAt IS NULL` est neutralisée par le commentaire `--`.

3. **Données prouvant l'identité obtenue :**
   La réponse JSON de `POST /rest/user/login` contient le champ `authentication.umail` égal à `bender@juice-sh.op` (ainsi que l'interface utilisateur dans le menu du compte qui affiche l'adresse de Bender) et la notification de validation du défi *Login Bender*.

4. **Impact potentiel sur l'API d'un projet intégrateur :**
   Un attaquant pourrait usurper l'identité de n'importe quel utilisateur ou administrateur dont il connaît l'email, accéder à ses données confidentielles, effectuer des actions sensibles en son nom et compromettre l'intégrité du système.

5. **Exemple de correction en Spring Boot avec `JdbcTemplate` :**
   Voir la section *Exemples de remédiation* en Phase 5 ci-dessous (utilisation de placeholders `?` afin que l'email et le mot de passe restent traités comme de simples données et jamais comme du code SQL).

## Phase 4 : Défi DOM XSS

**Objectif :** exécuter le payload exigé par le défi officiel via la barre de recherche et analyser le trajet de la donnée dans le navigateur.

### Démarche et preuves

En recherchant une chaîne distinctive (`preuves5`) dans la barre de recherche, on observe que l'URL devient `http://localhost:3000/#/search?q=preuves5` : le terme saisi est transmis via le paramètre `q` puis reflété dans le DOM de la page de résultats.

![Recherche de la chaîne preuves5 et réflexion dans l'URL](./Pasted%20image%2020261129114154.png)

Nous saisissons ensuite le payload exigé par le défi dans le champ de recherche : ``<iframe src="javascript:alert(`xss`)">``.

![Exécution du payload DOM XSS](./Pasted%20image%2020261129114238.png)

![Validation du défi DOM XSS](./Pasted%20image%2020261129114251.png)

### Analyse (« ce qui s'est passé »)

1. **Source contrôlée et sink DOM :**
   - **Source :** le paramètre d'URL `q` lu côté Angular (`this.route.snapshot.queryParams.q` dans `juice-shop/frontend/src/app/search-result/search-result.component.ts`).
   - **Traitement vulnérable et sink :** le composant désactive la protection XSS d'Angular via `this.sanitizer.bypassSecurityTrustHtml(queryParam)` (`search-result.component.ts:146`), puis injecte la valeur comme HTML brut dans le DOM via `<span id="searchValue" [innerHTML]="searchValue"></span>` (`search-result.component.html:11`).

2. **Pourquoi s'agit-il d'une XSS DOM et non d'une XSS stockée ?**
   Le payload n'est pas enregistré en base de données côté serveur : il provient directement de l'URL côté client (`#/search?q=...`) et est injecté dans le DOM par le code JavaScript du navigateur (Angular) sans rechargement serveur.

3. **Pourquoi une validation uniquement côté serveur peut-elle manquer ce problème ?**
   La partie après `#` (fragment d'URL) n'est même pas envoyée au serveur HTTP, et le rendu du terme recherché est effectué entièrement côté client par le frontend. Le serveur ne voit donc pas comment le navigateur interprète la chaîne dans le DOM.

4. **Ce qu'un script injecté peut faire même si un cookie est `HttpOnly` :**
   Un cookie `HttpOnly` n'est pas lisible par `document.cookie`, mais le script exécuté dans l'origine de l'application peut toujours effectuer des requêtes `fetch`/`XMLHttpRequest` authentifiées (le navigateur joint automatiquement les cookies ou le script lit le JWT dans `localStorage`), lire les réponses de l'API, exfiltrer des données, modifier le DOM (phishing) ou déclencher des actions privilégiées au nom de la victime.

5. **Correction frontend et défense en profondeur CSP :**
   Supprimer `bypassSecurityTrustHtml` et remplacer `[innerHTML]` par l'interpolation Angular `{{ searchValue }}` (ou `[textContent]`). Côté Spring Boot, ajouter un en-tête `Content-Security-Policy` restrictif en défense en profondeur (voir les exemples en Phase 5).

## Phase 5 : Synthèse et remédiation

### 1. Chaînes causales par défi

#### Défi 1 : Login Admin (SQL Injection — contournement d'authentification)
- **Entrée contrôlée :** champ `email` du formulaire de connexion (`POST /rest/user/login`) avec le payload `admin@juice-sh.op'--` et un mot de passe quelconque non vide.
- **Traitement vulnérable :** concaténation directe de `req.body.email` dans une requête SQL brute dans `juice-shop/routes/login.ts:34` (`models.sequelize.query(...)`) sans requête préparée.
- **Règle de sécurité contournée :** vérification du couple identifiant / mot de passe (la clause `AND password = '...' AND deletedAt IS NULL` est commentée par `--`) et contrôle d'accès administrateur.
- **Impact :** prise de contrôle du compte administrateur sans connaître son mot de passe, obtention d'un jeton JWT privilégié et accès aux fonctionnalités d'administration.
- **Correction :** remplacer la concaténation SQL par une requête préparée (paramètres liés) ou une méthode ORM sécurisée (`UserModel.findOne({ where: { email, password } })` côté Node/Sequelize, ou `JdbcTemplate` avec placeholders `?` côté Spring Boot).
- **Test de non-régression :**
  - rejouer `admin@juice-sh.op'--` → doit retourner `401 Unauthorized` ;
  - tester une connexion légitime avec un couple email/mot de passe valide → doit retourner `200 OK` avec un jeton valide.

#### Défi 2 : Login Bender (SQL Injection — ciblage d'un compte précis)
- **Entrée contrôlée :** champ `email` du formulaire de connexion avec `bender@juice-sh.op'--` (adresse identifiée via les commentaires produits et le format `@juice-sh.op`).
- **Traitement vulnérable :** même concaténation directe dans `juice-shop/routes/login.ts:34`, où la clause `WHERE email = 'bender@juice-sh.op'` reste active tandis que la vérification du mot de passe est commentée par `--`.
- **Règle de sécurité contournée :** authentification par mot de passe sur un compte utilisateur ciblé (usurpation d'identité ciblée plutôt que simple récupération de la première ligne de la table `Users`).
- **Impact :** compromission de n'importe quel compte dont l'adresse email est connue ou devinable, accès aux données personnelles, commandes, panier et actions au nom de la victime.
- **Correction :** utiliser des requêtes préparées avec liaison de paramètres afin que la valeur saisie soit toujours interprétée comme une donnée littérale et jamais comme de la syntaxe SQL, associée à un hachage de mot de passe robuste (BCrypt / Argon2id) vérifié côté application.
- **Test de non-régression :**
  - rejouer `bender@juice-sh.op'--` et `' OR 1=1--` → doivent retourner `401 Unauthorized` ;
  - vérifier qu'un compte légitime (y compris avec des caractères spéciaux comme une apostrophe dans le nom ou l'email) peut toujours s'authentifier normalement.

#### Défi 3 : DOM XSS (Cross-Site Scripting côté client)
- **Entrée contrôlée :** paramètre d'URL `q` alimenté par la barre de recherche (`http://localhost:3000/#/search?q=...`), par exemple avec le payload ``<iframe src="javascript:alert(`xss`)">``.
- **Traitement vulnérable :** désactivation explicite de la protection Angular dans `juice-shop/frontend/src/app/search-result/search-result.component.ts:146` via `this.sanitizer.bypassSecurityTrustHtml(queryParam)`, puis injection directe dans le DOM via le sink `[innerHTML]="searchValue"` dans `search-result.component.html:11`.
- **Règle de sécurité contournée :** séparation entre données affichées et code HTML/JavaScript exécutable dans le navigateur (Same-Origin Policy contournée par exécution dans l'origine légitime de l'application).
- **Impact :** exécution arbitraire de JavaScript dans le navigateur de la victime : vol de jetons stockés dans `localStorage`/`sessionStorage`, appels API authentifiés au nom de l'utilisateur (même si les cookies sont `HttpOnly`), modification du DOM (phishing interne) ou exfiltration de données.
- **Correction :** supprimer l'appel à `bypassSecurityTrustHtml` et afficher le terme recherché comme texte brut via l'interpolation Angular (`{{ searchValue }}`) ou `[textContent]`, au lieu de `[innerHTML]`. En défense en profondeur côté backend (Spring Boot), ajouter un en-tête `Content-Security-Policy` strict interdisant les scripts inline et restreignant les sources autorisées.
- **Test de non-régression :**
  - rechercher ``<iframe src="javascript:alert(`xss`)">`` → aucune alerte ni balise `<iframe>` interprétée ; la chaîne s'affiche littéralement comme texte ;
  - rechercher un terme normal (ex. `apple`) → les produits correspondants s'affichent correctement.

---

### 2. Exemples de remédiation (Spring Boot et Frontend)

#### Requête préparée en Spring Boot (`JdbcTemplate`)
```java
String sql = "SELECT id, email, password_hash, role FROM users WHERE email = ? AND deleted_at IS NULL";
User user = jdbcTemplate.queryForObject(sql, userRowMapper, email);
// Vérification du mot de passe via PasswordEncoder (BCrypt/Argon2)
if (user != null && passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
    // Authentification valide
}
```
La structure SQL est compilée séparément des paramètres (`?`) : une entrée contenant `'--` reste une simple chaîne de caractères comparée à la colonne `email` et ne peut pas modifier la grammaire de la requête.

#### Correction du rendu XSS (Angular) et défense en profondeur (CSP Spring Boot)
- **Frontend :** remplacer `[innerHTML]="searchValue"` et `bypassSecurityTrustHtml(queryParam)` par un rendu textuel échappé par défaut :
```html
<span id="searchValue">{{ searchValue }}</span>
```
- **Défense en profondeur (Spring Security CSP) :**
```java
http.headers(headers -> headers
    .contentSecurityPolicy(csp -> csp
        .policyDirectives("default-src 'self'; script-src 'self'; object-src 'none'; frame-ancestors 'none'")
    )
);
```
La CSP ne remplace pas la correction du sink DOM, mais limite l'impact en bloquant l'exécution de scripts inline ou de sources non approuvées si une faille XSS venait à réapparaître.

---

### 3. Synthèse commune

1. **Point commun entre SQLi et XSS malgré leurs environnements d'exécution différents :**
   Dans les deux cas, la cause racine est l'**absence de séparation entre les données non fiables (contrôlées par l'utilisateur) et le code interprété** (requête SQL exécutée par le SGBD côté serveur pour la SQLi ; balisage HTML/JavaScript exécuté par le navigateur côté client pour la XSS). L'application concatène ou injecte directement une donnée dans un contexte d'interprétation sans paramétrage ni encodage contextuel adapté.

2. **Pourquoi un filtre qui supprime quelques mots-clés ne constitue-t-il pas une correction suffisante ?**
   Une approche par liste noire (filtrage de `'`, `--`, `OR`, `<script>`, `<iframe>`, etc.) est facilement contournable : encodages multiples, variations de casse, commentaires alternatifs (`/* */`, `#`), autres balises ou gestionnaires d'événements (`<img onerror=...>`, `<svg onload=...>`). De plus, elle peut casser des données légitimes (par exemple un nom contenant une apostrophe ou une recherche technique). Seuls les mécanismes structurels — **requêtes préparées** pour SQL et **encodage contextuel / rendu textuel** pour le DOM — éliminent la vulnérabilité à la racine.

3. **Preuves à rejouer après correction pour démontrer la sécurité et l'absence de régression :**
   - **Preuves de sécurité (tests négatifs) :** rejouer exactement les payloads d'exploitation (`admin@juice-sh.op'--`, `bender@juice-sh.op'--`, `' OR 1=1--`, ``<iframe src="javascript:alert(`xss`)">``) et vérifier les réponses HTTP (`401` sur `/rest/user/login`) ainsi que l'inspecteur DOM (texte échappé, aucune exécution JS, en-tête `Content-Security-Policy` présent).
   - **Preuves de non-régression (tests positifs) :** vérifier qu'une connexion avec des identifiants valides aboutit (`200 OK` + session fonctionnelle), que des entrées contenant des caractères spéciaux légitimes fonctionnent sans erreur SQL, et que la recherche de produits retourne les résultats attendus.

4. **Limitation des informations sensibles dans les captures et les journaux du projet intégrateur :**
   - **Dans les captures et rapports :** tronquer ou masquer les jetons JWT, cookies de session, mots de passe, clés API et données personnelles (ne conserver que les métadonnées utiles comme le code HTTP, l'identifiant technique ou un extrait masqué du jeton).
   - **Dans les journaux applicatifs (logs) :** ne jamais journaliser les mots de passe en clair, les en-têtes `Authorization` / `Cookie`, ni les corps complets de requêtes sensibles ; utiliser un filtre de masquage (redaction) sur les champs sensibles, séparer les journaux de sécurité des messages retournés au client (pas de stack traces ni d'erreurs SQL exposées en production) et appliquer une politique de rétention et de contrôle d'accès sur les fichiers de logs.


