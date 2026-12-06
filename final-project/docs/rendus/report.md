# Rapport d'audit de sécurité — API Tâches Étudiants

| Métadonnée | Valeur |
| :--- | :--- |
| **Jalon** | Jalon 2 (J2) — Rapport d'audit technique |
| **Auditeur** | Youssef Fellah (`ind4x_`) |
| **Développeur** | Youssef Fellah (`ind4x_`) |
| **Qualité & Conformité** | Youssef Fellah (`ind4x_`) |
| **Périmètre** | [`api-taches-etudiants`](../../api-taches-etudiants) (Spring Boot 3.3.4 / H2) |

Ce document constitue le livrable du **Jalon 2 (J2)** du projet intégrateur DevSecOps. Il détaille les vulnérabilités identifiées par audit de code source sur l'application [`api-taches-etudiants`](../../api-taches-etudiants) dans le prolongement de la modélisation des menaces ([STRIDE.md](./STRIDE.md)), les classe par ordre de gravité justifié (CVSS v3.1), et associe à chaque faille la localisation exacte dans le code, l'extrait incriminé, l'emplacement dédié aux preuves Burp Suite locales et les recommandations de remédiation.

---

## 1. Synthèse exécutive et périmètre

L'audit couvre l'ensemble des contrôleurs REST, des entités JPA, des utilitaires cryptographiques et de la configuration Spring Boot 3.3.4 (`pom.xml` et `application.properties`). Il couvre intégralement les **6 familles** exigées par le cahier des charges : injection SQL, XSS, authentification et sessions, JWT, contrôle d'accès (IDOR/BOLA) et exposition de données.

Au total, **10 vulnérabilités distinctes** ont été documentées :

| Gravité | Nombre | Identifiants |
| :--- | :---: | :--- |
| **Critique** | 3 | `F-01`, `F-03`, `F-04` |
| **Élevée** | 5 | `F-06`, `F-08`, `F-02`, `F-05`, `F-07` |
| **Moyenne** | 2 | `F-09`, `F-10` |

---

## 2. Tableau récapitulatif classé par gravité

Le tableau ci-dessous présente l'ensemble des failles classées par score CVSS v3.1 décroissant.

| ID | Titre de la vulnérabilité | Famille | Endpoint / Composant | OWASP / CWE | CVSS v3.1 | Gravité |
| :--- | :--- | :--- | :--- | :--- | :---: | :--- |
| **F-01** | Injection SQL sur la recherche de tâches | Injection SQL | `GET /api/tasks/search` (`TaskController.java`) | A03:2021 / CWE-89 | **9.8** | **Critique** |
| **F-03** | Console d'administration H2 exposée sans mot de passe | Configuration / Accès | `/h2-console` (`application.properties`) | A05:2021 / CWE-284 | **9.8** | **Critique** |
| **F-04** | Absence totale de vérification JWT, secret en dur et absence d'expiration | JWT & Auth | `JwtUtil.java`, `application.properties`, `pom.xml` | A07:2021 / CWE-345 | **9.1** | **Critique** |
| **F-06** | Contrôle d'accès défaillant (IDOR/BOLA) sur les tâches | Contrôle d'accès (IDOR) | `GET/POST/DELETE /api/tasks` (`TaskController.java`) | A01:2021 / CWE-639 | **8.6** | **Élevée** |
| **F-08** | Cross-Site Scripting (XSS) stocké dans les commentaires et tâches | XSS | `POST /api/tasks/{id}/comments`, `POST /api/tasks` | A03:2021 / CWE-79 | **8.2** | **Élevée** |
| **F-02** | Élévation de privilèges admin via en-tête client `X-Role` | Contrôle d'accès | `GET /api/admin/users` (`AdminController.java`) | A01:2021 / CWE-287 | **7.5** | **Élevée** |
| **F-05** | Exposition d'entités `User` complètes (hash MD5 et emails) | Exposition de données | `GET /api/users/{id}`, `POST /api/auth/login`, relations JPA | A01:2021 / CWE-200 | **7.5** | **Élevée** |
| **F-07** | Hachage des mots de passe par MD5 sans sel cryptographique | Authentification & Crypto | `PasswordUtil.java`, `data.sql` | A02:2021 / CWE-328 | **7.5** | **Élevée** |
| **F-09** | Divulgation de stack traces et politique CORS permissive (`*`) | Exposition / Config | `application.properties`, tous les contrôleurs | A05:2021 / CWE-209 | **5.3** | **Moyenne** |
| **F-10** | Absence de limitation de débit et de journalisation d'audit | Auth / Sessions & Audit | Ensemble des contrôleurs REST | A09:2021 / CWE-778 | **5.3** | **Moyenne** |

---

## 3. Fiches détaillées des vulnérabilités

Les sections suivantes documentent chaque faille de manière reproductible, classée par gravité décroissante.

### F-01 — Injection SQL sur la recherche de tâches

- **Famille :** Injection SQL
- **Gravité :** Critique — **CVSS v3.1 : 9.8** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H`)
- **Références :** OWASP A03:2021 (Injection) · CWE-89 · STRIDE `T` (`P2`)
- **Endpoint :** `GET /api/tasks/search?title=<valeur>`
- **Localisation :** [`TaskController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/TaskController.java#L86-L91) (lignes 86 à 91)

#### Cause racine et mécanisme
Le paramètre HTTP `title` issu de la chaîne de requête est concaténé directement dans une requête SQL native transmise à `entityManager.createNativeQuery(sql, Task.class)` sans liaison de paramètre ni validation. L'interpréteur SQL de la base H2 ne peut pas distinguer les données utilisateur de la structure de la requête.

#### Preuve statique (extrait de code)
```java
// TaskController.java, lignes 86-91
@GetMapping("/search")
public List<?> search(@RequestParam String title) {
    String sql = "SELECT * FROM tasks WHERE title LIKE '%" + title + "%'";
    Query query = entityManager.createNativeQuery(sql, Task.class);
    return query.getResultList();
}
```

#### Preuve dynamique (Burp Suite Repeater)

Requête nominale et mise en évidence de l'interprétation SQL sur `GET /api/tasks/search` :

![F-01 — Comportement nominal](./captures/f01-sqli-burp-normal.png)

![F-01 — Erreur d'interprétation SQL](./captures/f01-sqli-burp-sql.png)

#### Impact et justification de la gravité
L'endpoint est accessible sans authentification (`PR:N`). Une manipulation de la clause `WHERE` permet d'altérer la logique de sélection ou d'extraire des données issues d'autres tables de la base `tachesdb` (notamment la table `users`), justifiant un score critique de 9.8.

#### Remédiation recommandée
Supprimer l'usage direct d'`EntityManager` et remplacer la méthode par une requête dérivée Spring Data JPA (`taskRepository.findByTitleContainingIgnoreCase(title)`) ou une requête JPQL paramétrée (`:title`).

---

### F-02 — Élévation de privilèges administrateur via en-tête client `X-Role`

- **Famille :** Contrôle d'accès
- **Gravité :** Élevée — **CVSS v3.1 : 7.5** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:N/A:N`)
- **Références :** OWASP A01:2021 (Broken Access Control) · CWE-287 / CWE-290 · STRIDE `E` (`P1`)
- **Endpoint :** `GET /api/admin/users`
- **Localisation :** [`AdminController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/AdminController.java#L26-L33) (lignes 26 à 33)

#### Cause racine et mécanisme
La vérification d'autorisation repose exclusivement sur la comparaison de la chaîne d'un en-tête HTTP arbitraire envoyé par le client (`X-Role`) avec la constante `"ADMIN"`. Aucune authentification ni vérification cryptographique d'un jeton JWT n'est effectuée.

#### Preuve statique (extrait de code)
```java
// AdminController.java, lignes 26-33
@GetMapping("/users")
public ResponseEntity<?> listUsers(@RequestHeader(value = "X-Role", required = false) String role) {
    if (!"ADMIN".equals(role)) {
        return ResponseEntity.status(403).body(Map.of("error", "acces reserve aux admins"));
    }
    List<User> users = userRepository.findAll();
    return ResponseEntity.ok(users);
}
```

#### Preuve dynamique (Burp Suite Repeater)

Accès à `GET /api/admin/users` via l'en-tête client `X-Role` :

![F-02 — Accès administrateur via en-tête client](./captures/f02-admin-header-burp.png)

#### Impact et justification de la gravité
Tout client externe non authentifié obtient immédiatement un accès de niveau administrateur et récupère l'intégralité de la table `users` (emails, rôles, hash MD5). L'absence de tout prérequis d'accès justifie la criticité maximale.

#### Remédiation recommandée
Supprimer le paramètre `@RequestHeader("X-Role")`, intégrer Spring Security avec un filtre JWT vérifiant la signature et l'expiration du jeton, et protéger `/api/admin/**` par `@PreAuthorize("hasRole('ADMIN')")` en extrayant le rôle uniquement des claims signés côté serveur.

---

### F-03 — Console d'administration H2 exposée publiquement sans mot de passe

- **Famille :** Configuration / Contrôle d'accès
- **Gravité :** Critique — **CVSS v3.1 : 9.8** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H`)
- **Références :** OWASP A05:2021 (Security Misconfiguration) · CWE-284 · STRIDE `E` (`P3`)
- **Endpoint :** `GET/POST /h2-console`
- **Localisation :** [`application.properties`](../../api-taches-etudiants/src/main/resources/application.properties#L4-L15) (lignes 4 à 15)

#### Cause racine et mécanisme
La console web H2 est activée par défaut sur `/h2-console` sans aucune couche d'authentification Spring Security, et la source de données embarquée utilise les identifiants par défaut `sa` avec un mot de passe vide.

#### Preuve statique (extrait de code)
```properties
# application.properties, lignes 4-15
spring.datasource.url=jdbc:h2:mem:tachesdb
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=
...
# console H2 pour debug
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
```

#### Preuve dynamique (Navigateur)

Connexion à `/h2-console` avec `jdbc:h2:mem:tachesdb`, utilisateur `sa` et mot de passe vide, puis accès direct aux tables :

![F-03 — Formulaire de connexion H2](./captures/f03-h2-console-login.png)

![F-03 — Accès direct aux tables H2](./captures/f03-h2-console-access.png)

#### Impact et justification de la gravité
L'exposition de la console SQL donne un contrôle total en lecture, écriture et suppression sur toute la base de données, et expose potentiellement le serveur à une exécution de code arbitraire via les fonctionnalités natives d'alias Java de H2.

#### Remédiation recommandée
Passer `spring.h2.console.enabled=false` dans `application.properties` (ne l'activer que dans un profil local dédié non déployé) et définir un mot de passe robuste externalisé pour la source de données.

---

### F-04 — Absence de vérification JWT, clé secrète codée en dur et absence d'expiration

- **Famille :** JWT et Authentification
- **Gravité :** Critique — **CVSS v3.1 : 9.1** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:N`)
- **Références :** OWASP A07:2021 (Identification and Authentication Failures) · CWE-345 / CWE-798 / CWE-613 · STRIDE `S` (`P5`)
- **Endpoints :** `POST /api/auth/login` et l'ensemble des routes protégées théoriquement
- **Localisation :**
  - [`JwtUtil.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/util/JwtUtil.java#L18-L40) (lignes 18 à 40)
  - [`application.properties`](../../api-taches-etudiants/src/main/resources/application.properties#L17) (ligne 17)
  - [`pom.xml`](../../api-taches-etudiants/pom.xml#L24-L55) (absence de `spring-boot-starter-security`)

#### Cause racine et mécanisme
Trois défauts critiques se cumulent sur la gestion des jetons :
1. **Aucune vérification côté serveur :** `JwtUtil.getUsername(String token)` est définie aux lignes 33-40 mais n'est appelée par aucun contrôleur ni filtre HTTP. L'API accepte toutes les requêtes sans en-tête `Authorization`.
2. **Absence d'expiration (`exp`) :** `generateToken` appelle `setIssuedAt(new Date())` sans jamais appeler `setExpiration(...)` ; un jeton émis reste valide indéfiniment.
3. **Secret statique versionné :** la clé de signature HMAC (`jwt-secret-mundiapolis-2026-taches`) est stockée en clair dans `application.properties` (et donc exposée dans le dépôt Git).

#### Preuve statique (extrait de code)
```java
// JwtUtil.java, lignes 18-30
@Value("${jwt.secret}")
private String secret;

public String generateToken(User user) {
    return Jwts.builder()
            .setSubject(user.getUsername())
            .claim("userId", user.getId())
            .claim("role", user.getRole())
            .setIssuedAt(new Date())
            .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
            .compact();
}
```
```properties
# application.properties, ligne 17
jwt.secret=jwt-secret-mundiapolis-2026-taches
```

#### Preuve dynamique (Burp Suite Repeater)

Émission d'un jeton JWT sur `POST /api/auth/login` et inspection des claims (absence de `exp`) :

![F-04 — Réponse d'authentification et JWT](./captures/f04-jwt-burp-01.png)

![F-04 — Inspection des claims JWT](./captures/f04-jwt-burp-02.png)

#### Impact et justification de la gravité
L'authentification est contournable sur l'ensemble des routes métier, un jeton dérobé ne peut ni expirer ni être révoqué, et la connaissance du secret versionné permet de forger des jetons valides pour n'importe quel compte (dont `admin`).

#### Remédiation recommandée
Ajouter `spring-boot-starter-security`, implémenter un `OncePerRequestFilter` validant systématiquement l'en-tête `Authorization: Bearer <token>`, injecter la clé secrète (minimum 256 bits aléatoires) par variable d'environnement (`JWT_SECRET`), purger le secret de l'historique Git, et fixer une durée de vie courte (`setExpiration`, par exemple 1 heure).

---

### F-05 — Exposition d'entités `User` complètes (empreintes MD5 et emails)

- **Famille :** Exposition de données
- **Gravité :** Élevée — **CVSS v3.1 : 7.5** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:N/A:N`)
- **Références :** OWASP A01:2021 / A02:2021 · CWE-200 / CWE-359 · STRIDE `I` (`P4`)
- **Endpoints :** `GET /api/users/{id}`, `POST /api/auth/login`, `GET /api/tasks/{id}`, `GET /api/tasks/{id}/comments`, `GET /api/admin/users`
- **Localisation :**
  - [`User.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/model/User.java#L22-L29) (lignes 22 à 29 — aucune annotation `@JsonIgnore`)
  - [`UserController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/UserController.java#L25-L32) (lignes 25 à 32)
  - [`AuthController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/AuthController.java#L54-L57) (lignes 54 à 57)

#### Cause racine et mécanisme
Les contrôleurs retournent directement les entités JPA (`User`, `Task`, `Comment`) dans `ResponseEntity.ok(...)`. Comme `User.password` ne porte pas `@JsonIgnore` et qu'aucun DTO n'est utilisé, Jackson sérialise le champ `password` (empreinte MD5), l'`email` et le `role` dans chaque réponse JSON directe ou imbriquée (`Task.owner`, `Comment.author`). De plus, `GET /api/users/{id}` ne requiert aucune authentification et permet l'énumération séquentielle des comptes (`id=1, 2, 3...`).

#### Preuve statique (extrait de code)
```java
// UserController.java, lignes 25-32
@GetMapping("/{id}")
public ResponseEntity<?> getOne(@PathVariable Long id) {
    Optional<User> user = userRepository.findById(id);
    if (user.isEmpty()) {
        return ResponseEntity.notFound().build();
    }
    return ResponseEntity.ok(user.get());
}
```
```java
// User.java, lignes 22-29 (sérialisé intégralement par Jackson)
@Column(name = "password")
private String password;

@Column(name = "email")
private String email;
```

#### Preuve dynamique (Burp Suite Repeater)

Consultation de `GET /api/users/1` sans authentification exposant l'entité complète :

![F-05 — Exposition de l'entité User](./captures/f05-data-exposure-burp.png)

#### Impact et justification de la gravité
Toute personne peut collecter sans authentification les adresses email (données personnelles RGPD) et les empreintes de mots de passe de tous les utilisateurs, y compris de l'administrateur. Combinée à `F-07` (MD5 sans sel), cette fuite conduit à la compromission directe des comptes.

#### Remédiation recommandée
Introduire des DTO de sortie dédiés (`UserResponseDTO`, `TaskResponseDTO`, `CommentResponseDTO`) exposant uniquement les champs non sensibles, ajouter `@JsonIgnore` sur `User.password` en défense en profondeur, et restreindre `GET /api/users/{id}` au titulaire du compte ou à un administrateur authentifié.

---

### F-06 — Contrôle d'accès défaillant (IDOR / BOLA) sur les tâches

- **Famille :** Contrôle d'accès (IDOR)
- **Gravité :** Élevée — **CVSS v3.1 : 8.6** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:L/A:L`)
- **Références :** OWASP A01:2021 (Broken Access Control) · CWE-639 · STRIDE `T` / `I` (`P6`)
- **Endpoints :** `GET /api/tasks?userId={id}`, `POST /api/tasks`, `GET /api/tasks/{id}`, `DELETE /api/tasks/{id}`
- **Localisation :** [`TaskController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/TaskController.java#L43-L83) (lignes 43 à 83)

#### Cause racine et mécanisme
Chaque opération CRUD sur les tâches fait confiance à un identifiant fourni directement par le client (`userId` en paramètre ou corps JSON, `id` en variable de chemin) sans jamais vérifier l'identité de l'appelant ni l'appartenance de la ressource. Il en va de même sur `POST /api/tasks/{id}/comments` ([`CommentController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/CommentController.java#L52), ligne 52) où `userId` est librement choisi dans le corps de la requête.

#### Preuve statique (extrait de code)
```java
// TaskController.java, lignes 43-50 et 76-83
@GetMapping
public ResponseEntity<?> list(@RequestParam Long userId) {
    Optional<User> user = userRepository.findById(userId);
    if (user.isEmpty()) {
        return ResponseEntity.notFound().build();
    }
    return ResponseEntity.ok(taskRepository.findByOwner(user.get()));
}

@DeleteMapping("/{id}")
public ResponseEntity<?> delete(@PathVariable Long id) {
    if (!taskRepository.existsById(id)) {
        return ResponseEntity.notFound().build();
    }
    taskRepository.deleteById(id);
    return ResponseEntity.ok(Map.of("message", "tache supprimee"));
}
```

#### Preuve dynamique (Burp Suite Repeater)

Consultation des tâches d'utilisateurs tiers sans authentification via `GET /api/tasks?userId=...` :

![F-06 — Accès tâches utilisateur 1](./captures/f06-idor-tasks-burp-01.png)

![F-06 — Accès tâches utilisateur 2](./captures/f06-idor-tasks-burp-02.png)

#### Impact et justification de la gravité
Un étudiant ou un tiers anonyme peut lire les tâches privées des autres utilisateurs, créer des tâches ou commentaires sous leur identité, et détruire leurs données par simple incrémentation des identifiants.

#### Remédiation recommandée
Déterminer systématiquement l'utilisateur courant depuis le `SecurityContext` alimenté par le JWT vérifié (ignorer tout `userId` envoyé par le client lors de la création) et contrôler explicitement `task.getOwner().getId().equals(currentUser.getId())` avant toute lecture, modification ou suppression.

---

### F-07 — Hachage des mots de passe par MD5 sans sel cryptographique

- **Famille :** Authentification et Cryptographie
- **Gravité :** Élevée — **CVSS v3.1 : 7.5** (`AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:N/A:N`)
- **Références :** OWASP A02:2021 (Cryptographic Failures) · CWE-328 / CWE-916 · STRIDE `S` (`P7`)
- **Localisation :**
  - [`PasswordUtil.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/util/PasswordUtil.java#L10-L26) (lignes 10 à 26)
  - [`data.sql`](../../api-taches-etudiants/src/main/resources/data.sql#L2-L5) (lignes 2 à 5)

#### Cause racine et mécanisme
`PasswordUtil.hash` utilise `MessageDigest.getInstance("MD5")` sans sel aléatoire ni fonction de dérivation lente, et `PasswordUtil.check` effectue une comparaison simple par `String.equals` (non résistante aux attaques temporelles). Les comptes préchargés dans `data.sql` stockent également des empreintes MD5 brutes de 32 caractères hexadécimaux.

#### Preuve statique (extrait de code)
```java
// PasswordUtil.java, lignes 10-26
public static String hash(String password) {
    try {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] digest = md.digest(password.getBytes());
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    } catch (NoSuchAlgorithmException e) {
        throw new RuntimeException(e);
    }
}

public static boolean check(String password, String hash) {
    return hash(password).equals(hash);
}
```

#### Preuve dynamique (Burp Suite Repeater)

Deux comptes créés avec le même mot de passe produisent exactement la même empreinte MD5 de 32 caractères hexadécimaux (absence de sel) :

![F-07 — Empreintes MD5 identiques sans sel](./captures/f07-md5-hash.png)

#### Impact et justification de la gravité
En cas d'accès aux empreintes (immédiat via `F-01`, `F-02`, `F-03` ou `F-05`), l'absence de sel et la rapidité de calcul de MD5 permettent de retrouver les mots de passe faibles quasi instantanément par tables précalculées ou attaque par dictionnaire.

#### Remédiation recommandée
Remplacer `PasswordUtil` par `BCryptPasswordEncoder` (coût >= 12) ou `Argon2PasswordEncoder` de Spring Security (sel unique aléatoire inclus dans chaque empreinte), et mettre en place une stratégie de migration invalidant les anciens hash MD5 (réinitialisation obligatoire ou migration contrôlée).

---

### F-08 — Cross-Site Scripting (XSS) stocké dans les commentaires et tâches

- **Famille :** XSS
- **Gravité :** Élevée — **CVSS v3.1 : 8.2** (`AV:N/AC:L/PR:N/UI:R/S:C/C:H/I:L/A:N`)
- **Références :** OWASP A03:2021 (Injection) · CWE-79 · STRIDE `T` (`P8`)
- **Endpoints :** `POST /api/tasks/{id}/comments`, `GET /api/tasks/{id}/comments`, `POST /api/tasks`
- **Localisation :**
  - [`CommentController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/CommentController.java#L46-L59) (lignes 46 à 59)
  - [`TaskController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/TaskController.java#L52-L65) (lignes 52 à 65 — `title` et `description` persistés sans échappement)
  - [`data.sql`](../../api-taches-etudiants/src/main/resources/data.sql#L16) (ligne 16 — présence déjà visible de balises HTML `<b>Attention</b>`)

#### Cause racine et mécanisme
La méthode `CommentController.add` persiste directement `body.get("content")` sans aucune validation de format, sans filtrage des balises HTML/JavaScript et sans encodage. La méthode `list` restitue ensuite le contenu brut dans la réponse JSON, ce qui rend tout client web rendant le commentaire comme HTML vulnérable au XSS stocké.

#### Preuve statique (extrait de code)
```java
// CommentController.java, lignes 46-59
@PostMapping
public ResponseEntity<?> add(@PathVariable Long id, @RequestBody Map<String, String> body) {
    Optional<Task> task = taskRepository.findById(id);
    if (task.isEmpty()) {
        return ResponseEntity.notFound().build();
    }
    Optional<User> author = userRepository.findById(Long.parseLong(body.get("userId")));
    if (author.isEmpty()) {
        return ResponseEntity.badRequest().body(Map.of("error", "utilisateur inconnu"));
    }
    Comment comment = new Comment(body.get("content"), task.get(), author.get());
    commentRepository.save(comment);
    return ResponseEntity.ok(comment);
}
```

#### Preuve dynamique (Burp Suite Repeater)

Enregistrement et restitution de balises HTML brutes non échappées sur `POST /api/tasks/1/comments` :

![F-08 — Stockage HTML brut dans les commentaires](./captures/f08-stored-xss-burp.png)

#### Impact et justification de la gravité
Un contenu malveillant enregistré en base s'exécute dans le navigateur de tout étudiant ou administrateur affichant les commentaires de la tâche, permettant potentiellement le vol de jetons stockés côté client ou l'exécution d'actions non autorisées.

#### Remédiation recommandée
Valider et borner la taille de `content` (`@NotBlank`, `@Size`), rejeter ou échapper strictement les caractères HTML côté serveur (par exemple via OWASP Java HTML Sanitizer ou `HtmlUtils.htmlEscape`), et configurer les en-têtes de sécurité HTTP (`Content-Security-Policy`, `X-Content-Type-Options: nosniff`).

---

### F-09 — Divulgation de stack traces et politique CORS permissive (`*`)

- **Famille :** Exposition de données / Configuration
- **Gravité :** Moyenne — **CVSS v3.1 : 5.3** (`AV:N/AC:L/PR:N/UI:N/S:U/C:L/I:N/A:N`)
- **Références :** OWASP A05:2021 (Security Misconfiguration) · CWE-209 / CWE-942 · STRIDE `I` (`P9`)
- **Localisation :**
  - [`application.properties`](../../api-taches-etudiants/src/main/resources/application.properties#L19-L20) (lignes 19 à 20)
  - `@CrossOrigin(origins = "*")` sur `AuthController.java:22`, `TaskController.java:30`, `CommentController.java:25`, `UserController.java:19`, `AdminController.java:19`

#### Cause racine et mécanisme
La configuration Spring Boot active systématiquement l'inclusion des messages d'exception et des traces complètes de pile (`always`) dans les réponses d'erreur HTTP. Par ailleurs, tous les contrôleurs déclarent `@CrossOrigin(origins = "*")`, autorisant n'importe quelle origine web externe à effectuer des requêtes cross-origin vers l'API.

#### Preuve statique (extrait de code)
```properties
# application.properties, lignes 19-20
server.error.include-message=always
server.error.include-stacktrace=always
```
```java
// Présent sur les 5 contrôleurs (ex. TaskController.java, ligne 30)
@CrossOrigin(origins = "*")
```

#### Preuve dynamique (Burp Suite Repeater)

Requête `GET /api/users/abc` avec en-tête `Origin: http://exemple.test` renvoyant `Access-Control-Allow-Origin: *` et la stack trace Java complète :

![F-09 — Stack trace complète et CORS permissif](./captures/f09-stacktrace-cors-burp.png)

#### Impact et justification de la gravité
Les traces d'erreur facilitent la reconnaissance de l'architecture interne (dialecte H2, structure des tables, classes Java) et accélèrent l'exploitation d'autres failles comme `F-01`. Le CORS ouvert élargit la surface d'attaque côté navigateur.

#### Remédiation recommandée
Définir `server.error.include-message=never` et `server.error.include-stacktrace=never`, centraliser la gestion des exceptions via un `@RestControllerAdvice` retournant des messages génériques, et remplacer `@CrossOrigin(origins = "*")` par une configuration CORS globale limitée à des origines explicitement autorisées.

---

### F-10 — Absence de limitation de débit et de journalisation d'audit

- **Famille :** Authentification / Sessions et Traçabilité
- **Gravité :** Moyenne — **CVSS v3.1 : 5.3** (`AV:N/AC:L/PR:N/UI:N/S:U/C:N/I:N/A:L`)
- **Références :** OWASP A09:2021 (Security Logging and Monitoring Failures) · CWE-307 / CWE-778 · STRIDE `D` / `R` (`P10`, `P11`)
- **Endpoints :** `POST /api/auth/login`, `POST /api/auth/register`, `DELETE /api/tasks/{id}`, `GET /api/admin/users`
- **Localisation :** [`AuthController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/AuthController.java#L31-L60), [`TaskController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/TaskController.java#L76-L83), [`AdminController.java`](../../api-taches-etudiants/src/main/java/com/mundiapolis/taches/web/AdminController.java#L26-L33)

#### Cause racine et mécanisme
Aucun mécanisme de limitation de débit (rate limiting) ni de verrouillage temporaire ne protège `/api/auth/login` contre les tentatives répétées par force brute ou `/api/auth/register` contre la création massive de comptes en mémoire H2. De plus, aucun logger applicatif (SLF4J) n'est instancié dans les contrôleurs pour tracer les échecs de connexion, suppressions de tâches ou consultations administrateur.

#### Preuve statique (extrait de code)
```java
// AuthController.java, lignes 46-60 (aucun compteur d'échecs, aucun log d'audit)
@PostMapping("/login")
public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
    String username = body.get("username");
    String password = body.get("password");

    Optional<User> user = userRepository.findByUsername(username);
    if (user.isPresent() && PasswordUtil.check(password, user.get().getPassword())) {
        String token = jwtUtil.generateToken(user.get());
        ...
        return ResponseEntity.ok(response);
    }
    return ResponseEntity.status(401).body(Map.of("error", "identifiants incorrects"));
}
```

#### Preuve dynamique (Burp Suite Repeater)

Tentatives répétées sur `POST /api/auth/login` sans limitation de débit (`429`) ni journalisation d'audit côté serveur :

![F-10 — Absence de limitation de débit](./captures/f10-no-ratelimit-logs.png)

#### Impact et justification de la gravité
Les comptes restent exposés aux tentatives automatisées de devinette de mots de passe, la base H2 en mémoire peut être saturée, et les incidents de sécurité (intrusions, suppressions malveillantes) ne laissent aucune piste d'audit exploitable.

#### Remédiation recommandée
Ajouter une limitation de débit sur les routes d'authentification et de création (par exemple via Bucket4j ou un filtre dédié renvoyant `429 Too Many Requests`), instaurer la pagination sur les listes, et journaliser via SLF4J les événements de sécurité clés (horodatage, utilisateur authentifié, action, statut) sans jamais écrire de mots de passe ni de jetons dans les logs.

---

## 4. Matrice de couverture des 6 familles du cahier des charges

Le tableau suivant vérifie la couverture complète du périmètre minimum exigé pour le Jalon 2 (6 familles et au moins 8 failles distinctes).

| Famille exigée (J2) | Failles documentées | Statut |
| :--- | :--- | :--- |
| **1. Injection SQL** | `F-01` | Couverte |
| **2. XSS** | `F-08` | Couverte |
| **3. Authentification et sessions** | `F-04`, `F-07`, `F-10` | Couverte |
| **4. Sécurité des JWT** | `F-04` | Couverte |
| **5. Contrôle d'accès (IDOR / Privilèges)** | `F-02`, `F-03`, `F-06` | Couverte |
| **6. Exposition de données et configuration** | `F-05`, `F-09` | Couverte |

---

## 5. Suite du projet (Jalon 3)

L'ensemble des 10 failles documentées ci-dessus (`F-01` à `F-10`) est accompagné de ses preuves statiques (code source) et dynamiques (captures Burp Suite / navigateur dans `./captures/`). Les correctifs correspondants, la migration cryptographique BCrypt, le rapport RGPD et la vérification de non-régression sont documentés dans [correction.md](./correction.md) et [rgpd.md](./rgpd.md).
