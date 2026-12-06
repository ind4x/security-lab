# Dossier de remédiation et durcissement — API Tâches Étudiants (Jalon 3)

| Métadonnée | Valeur |
| :--- | :--- |
| **Jalon** | Jalon 3 (J3) — Remédiation, Cryptographie & Conformité |
| **Auditeur** | Youssef Fellah (`ind4x_`) |
| **Développeur** | Youssef Fellah (`ind4x_`) |
| **Qualité & Conformité** | Youssef Fellah (`ind4x_`) |
| **Périmètre** | [`api-taches-etudiants-secure`](../../api-taches-etudiants-secure) (Spring Boot 3.3.4 / H2) |

Ce document présente l'ensemble des corrections apportées aux 10 vulnérabilités documentées dans le rapport d'audit ([report.md](./report.md)). Pour chaque faille, il indique les changements à effectuer, les extraits de code vulnérables (**avant**), les modifications implémentées (**après**), ainsi que la stratégie de migration cryptographique et de conformité RGPD (détaillée dans le rapport dédié [rgpd.md](./rgpd.md)).

Le code source complet corrigé est livré dans le dossier dédié [`api-taches-etudiants-secure`](../../api-taches-etudiants-secure), laissant l'application vulnérable initiale [`api-taches-etudiants`](../../api-taches-etudiants) intacte pour la comparaison avant/après en soutenance.

---

## 1. Plan des changements à effectuer (Synthèse `F-01` à `F-10`)

Le tableau ci-dessous recense chaque faille de l'audit, les fichiers impactés et la mesure implémentée dans `api-taches-etudiants-secure`.

| ID | Faille corrigée | Fichiers modifiés / ajoutés | Correction implémentée |
| :--- | :--- | :--- | :--- |
| **F-01** | Injection SQL (`GET /api/tasks/search`) | `TaskController.java`, `TaskRepository.java` | Suppression d'`EntityManager` et de la concaténation SQL ; utilisation de requêtes dérivées Spring Data JPA paramétrées (`findByOwnerAndTitleContainingIgnoreCase`). |
| **F-02** | Élévation admin via `X-Role: ADMIN` | `AdminController.java`, `SecurityConfig.java` | Suppression complète du paramètre `@RequestHeader("X-Role")` ; protection de `/api/admin/**` par Spring Security (`hasRole("ADMIN")`) basé sur un JWT signé. |
| **F-03** | Console H2 exposée (`/h2-console`, `sa`/vide) | `application.properties`, `SecurityConfig.java` | Désactivation `spring.h2.console.enabled=false`, externalisation des identifiants DB et règle `anyRequest().denyAll()`. |
| **F-04** | JWT non vérifié, secret en dur, sans `exp` | `pom.xml`, `JwtUtil.java`, `JwtAuthenticationFilter.java`, `SecurityConfig.java`, `application.properties` | Ajout de `spring-boot-starter-security`, filtre `OncePerRequestFilter` vérifiant chaque requête, secret externalisé via `JWT_SECRET` (>= 256 bits) et expiration `exp` à 1 heure. |
| **F-05** | Exposition d'entités `User` (hash MD5 + emails) | `User.java`, `dto/*Response.java`, tous les contrôleurs | Ajout de `@JsonIgnore` sur `User.password` et introduction des DTOs `UserResponse`, `TaskResponse` et `CommentResponse` (minimisation RGPD). |
| **F-06** | IDOR / BOLA sur tâches et profils | `TaskController.java`, `CommentController.java`, `UserController.java` | Extraction systématique de l'utilisateur courant depuis `Authentication` (JWT) ; contrôle strict `owner.id == currentUser.id` (ou `ADMIN`), sinon `403 Forbidden`. |
| **F-07** | Hachage MD5 sans sel | `PasswordUtil.java`, `DataInitializer.java` | Migration vers `BCryptPasswordEncoder(12)` avec sel unique automatique et rejet explicite de tout ancien hash non-BCrypt (MD5 invalidés). |
| **F-08** | XSS stocké dans les commentaires | `CommentController.java`, `TaskController.java`, `dto/*Request.java`, `SecurityConfig.java` | Validation Bean Validation (`@NotBlank`, `@Size`), échappement HTML via `HtmlUtils.htmlEscape(...)` et en-têtes `Content-Security-Policy` + `X-Content-Type-Options: nosniff`. |
| **F-09** | Stack traces (`always`) et CORS `*` | `application.properties`, `GlobalExceptionHandler.java`, `SecurityConfig.java`, tous les contrôleurs | Passage de `include-stacktrace` et `include-message` à `never`, gestionnaire d'erreurs générique `@RestControllerAdvice`, suppression de `@CrossOrigin(origins = "*")` au profit d'une liste blanche CORS. |
| **F-10** | Absence de rate limiting et de logs d'audit | `RateLimitFilter.java`, `TaskController.java`, contrôleurs | Limitation de débit par IP sur `/api/auth/**` (`429 Too Many Requests`), pagination bornée sur `/api/tasks`, et journalisation d'audit SLF4J des événements critiques. |

---

## 2. Détail des modifications (Avant / Après)

Les sous-sections suivantes présentent les extraits de code vulnérables de `api-taches-etudiants` et les corrections appliquées dans `api-taches-etudiants-secure`.

### 2.1 Correction F-01 : Requête paramétrée sur `/api/tasks/search`

**Avant (`api-taches-etudiants/.../TaskController.java`, lignes 86-91) :**
```java
@GetMapping("/search")
public List<?> search(@RequestParam String title) {
    String sql = "SELECT * FROM tasks WHERE title LIKE '%" + title + "%'";
    Query query = entityManager.createNativeQuery(sql, Task.class);
    return query.getResultList();
}
```

**Après (`api-taches-etudiants-secure/.../TaskController.java`) :**
```java
@GetMapping("/search")
public ResponseEntity<List<TaskResponse>> search(
        Authentication authentication,
        @RequestParam String title) {

    User currentUser = (User) authentication.getPrincipal();
    String escapedTitle = HtmlUtils.htmlEscape(title);
    List<Task> results = isAdmin(currentUser)
            ? taskRepository.findByTitleContainingIgnoreCase(escapedTitle)
            : taskRepository.findByOwnerAndTitleContainingIgnoreCase(currentUser, escapedTitle);

    return ResponseEntity.ok(results.stream().map(TaskResponse::from).toList());
}
```
La requête SQL est désormais générée et paramétrée par Hibernate/Spring Data JPA, et un étudiant ne recherche plus que dans ses propres tâches.

**Preuve après correction (`api-taches-etudiants-secure`) :**

![F-01 après correction — Requête paramétrée retournant liste vide](./captures/f01-after.png)

---

### 2.2 Correction F-02 : Suppression de l'en-tête `X-Role` et contrôle RBAC

**Avant (`api-taches-etudiants/.../AdminController.java`, lignes 26-33) :**
```java
@GetMapping("/users")
public ResponseEntity<?> listUsers(@RequestHeader(value = "X-Role", required = false) String role) {
    if (!"ADMIN".equals(role)) {
        return ResponseEntity.status(403).body(Map.of("error", "acces reserve aux admins"));
    }
    List<User> users = userRepository.findAll();
    return ResponseEntity.ok(users);
}
```

**Après (`api-taches-etudiants-secure/.../AdminController.java` + `SecurityConfig.java`) :**
```java
// AdminController.java : plus aucune lecture d'en-tete client, sortie via DTO
@GetMapping("/users")
public ResponseEntity<List<UserResponse>> listUsers(Authentication authentication) {
    User admin = (User) authentication.getPrincipal();
    log.info("AUDIT ADMIN_LIST_USERS actorId={} username={}", admin.getId(), admin.getUsername());

    List<UserResponse> users = userRepository.findAll()
            .stream()
            .map(UserResponse::from)
            .toList();
    return ResponseEntity.ok(users);
}
```
```java
// SecurityConfig.java : controle d'acces impose par Spring Security
.authorizeHttpRequests(auth -> auth
    .requestMatchers("/api/auth/register", "/api/auth/login").permitAll()
    .requestMatchers("/api/admin/**").hasRole("ADMIN")
    .requestMatchers("/api/**").authenticated()
    .anyRequest().denyAll()
)
```

**Preuve après correction (`X-Role: ADMIN` ignoré -> `403 Forbidden`) :**

![F-02 après correction — Refus 403 malgré X-Role ADMIN](./captures/f02-after.png)

---

### 2.3 Corrections F-03 et F-09 : Durcissement de `application.properties` et des erreurs

**Avant (`api-taches-etudiants/.../application.properties`, lignes 6-20) :**
```properties
spring.datasource.username=sa
spring.datasource.password=
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
jwt.secret=jwt-secret-mundiapolis-2026-taches
server.error.include-message=always
server.error.include-stacktrace=always
```

**Après (`api-taches-etudiants-secure/.../application.properties`) :**
```properties
spring.datasource.username=${DB_USERNAME:taches_app}
spring.datasource.password=${DB_PASSWORD}
spring.h2.console.enabled=false

jwt.secret=${JWT_SECRET}
jwt.expiration-ms=${JWT_EXPIRATION_MS:3600000}

app.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:5173}

server.error.include-message=never
server.error.include-stacktrace=never
server.error.include-binding-errors=never
```
Tous les `@CrossOrigin(origins = "*")` ont été retirés des contrôleurs et remplacés par `CorsConfigurationSource` dans `SecurityConfig.java`. Un `@RestControllerAdvice` (`GlobalExceptionHandler.java`) intercepte les exceptions pour renvoyer des réponses JSON génériques sans jamais exposer de trace de pile.

**Preuves après correction (F-03 console H2 bloquée et F-09 CORS rejeté sans stack trace) :**

![F-03 après correction — Accès /h2-console bloqué](./captures/f03-after.png)

![F-09 après correction — Origine non autorisée rejetée sans stack trace](./captures/f09-after.png)

---

### 2.4 Correction F-04 : Validation JWT stricte, expiration et filtre HTTP

**Avant (`api-taches-etudiants/.../JwtUtil.java`, lignes 22-30) :**
```java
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

**Après (`api-taches-etudiants-secure/.../JwtUtil.java` et `JwtAuthenticationFilter.java`) :**
- `@PostConstruct` vérifie au démarrage que `JWT_SECRET` est défini et fait au moins 32 octets (256 bits).
- `generateToken` impose `SignatureAlgorithm.HS256` et `.setExpiration(new Date(now.getTime() + expirationMs))` (1 heure par défaut).
- `JwtAuthenticationFilter` (`OncePerRequestFilter`) extrait `Authorization: Bearer <token>`, vérifie la signature et l'expiration, recharge l'utilisateur en base (garantissant qu'un compte supprimé ne peut plus utiliser un ancien jeton), et peuple le `SecurityContextHolder`.

**Preuve après correction (`POST /api/auth/login` : JWT avec `exp` et DTO sans `password`) :**

![F-04 après correction — Jeton JWT avec expiration et réponse minimisée](./captures/f04-after.png)

---

### 2.5 Correction F-05 : Minimisation des réponses par DTOs

**Avant (`api-taches-etudiants/.../UserController.java`, ligne 31 et `AuthController.java`, ligne 56) :**
```java
return ResponseEntity.ok(user.get()); // serialise aussi password (hash MD5)
```

**Après (`api-taches-etudiants-secure/.../dto/UserResponse.java` + `User.java`) :**
```java
// User.java : defense en profondeur
@JsonIgnore
@Column(name = "password", nullable = false, length = 100)
private String password;

// UserResponse.java : contrat de sortie minimal
public record UserResponse(Long id, String username, String email, String role) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
    }
}
```
Toutes les réponses d'API passent désormais par `UserResponse`, `TaskResponse` ou `CommentResponse`.

**Preuve après correction (`GET /api/users/1` : DTO minimal sans champ `password` + en-têtes de sécurité) :**

![F-05 après correction — Profil utilisateur sans hash](./captures/f05-after.png)

---

### 2.6 Correction F-06 : Vérification systématique de propriété (IDOR / BOLA)

**Avant (`api-taches-etudiants/.../TaskController.java`, lignes 44 et 77) :**
```java
@GetMapping
public ResponseEntity<?> list(@RequestParam Long userId) { ... }

@DeleteMapping("/{id}")
public ResponseEntity<?> delete(@PathVariable Long id) {
    taskRepository.deleteById(id);
    ...
}
```

**Après (`api-taches-etudiants-secure/.../TaskController.java`) :**
```java
@DeleteMapping("/{id}")
@Transactional
public ResponseEntity<?> delete(Authentication authentication, @PathVariable Long id) {
    User currentUser = (User) authentication.getPrincipal();
    Optional<Task> taskOpt = taskRepository.findById(id);
    if (taskOpt.isEmpty()) {
        return ResponseEntity.notFound().build();
    }
    Task task = taskOpt.get();
    if (!canAccess(currentUser, task)) {
        log.warn("AUDIT TASK_DELETE_DENIED taskId={} requesterId={}", id, currentUser.getId());
        return ResponseEntity.status(403).body(Map.of("error", "acces refuse"));
    }
    commentRepository.deleteByTask(task);
    taskRepository.delete(task);
    log.info("AUDIT TASK_DELETE taskId={} actorId={}", id, currentUser.getId());
    return ResponseEntity.ok(Map.of("message", "tache supprimee"));
}
```
Le même contrôle s'applique à `GET /api/tasks/{id}`, `GET/POST /api/tasks/{id}/comments` et `GET /api/users/{id}`. Lors de la création d'une tâche ou d'un commentaire, l'identité est toujours tirée du JWT (aucun `userId` n'est accepté dans le corps JSON).

**Preuve après correction (`GET /api/tasks?userId=3` : paramètre ignoré, seules les tâches du porteur du JWT sont renvoyées) :**

![F-06 après correction — Isolation stricte par propriétaire JWT](./captures/f06-after.png)

---

### 2.7 Correction F-07 : Migration cryptographique vers BCrypt et invalidation MD5

**Avant (`api-taches-etudiants/.../PasswordUtil.java`, lignes 10-26) :**
```java
MessageDigest md = MessageDigest.getInstance("MD5");
// hachage sans sel, comparaison par String.equals
```

**Après (`api-taches-etudiants-secure/.../PasswordUtil.java`) :**
```java
private static final int BCRYPT_STRENGTH = 12;
private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(BCRYPT_STRENGTH);

public static String hash(String password) {
    return ENCODER.encode(password);
}

public static boolean check(String rawPassword, String storedHash) {
    if (rawPassword == null || storedHash == null) {
        return false;
    }
    if (!isBcryptHash(storedHash)) {
        log.warn("Rejet d'une tentative d'authentification sur un hash non migre (format non BCrypt)");
        return false;
    }
    return ENCODER.matches(rawPassword, storedHash);
}
```
**Stratégie de migration des comptes historiques :**
1. `PasswordUtil.check` rejette systématiquement toute empreinte ne commençant pas par `$2a$`, `$2b$` ou `$2y$`. Les anciens hash MD5 ne permettent plus de se connecter.
2. Les comptes de démonstration sont initialisés par `DataInitializer.java` avec `BCryptPasswordEncoder(12)` (sel aléatoire unique par compte), supprimant les empreintes MD5 de `data.sql`.
3. En production, les comptes historiques doivent passer par une procédure de réinitialisation de mot de passe (lien à usage unique expirant) générant une nouvelle empreinte BCrypt.

---

### 2.8 Correction F-08 : Prévention du XSS stocké

**Avant (`api-taches-etudiants/.../CommentController.java`, ligne 56) :**
```java
Comment comment = new Comment(body.get("content"), task.get(), author.get());
```

**Après (`api-taches-etudiants-secure/.../CommentController.java`) :**
```java
String escapedContent = HtmlUtils.htmlEscape(request.content().trim());
Comment comment = new Comment(escapedContent, task, currentUser);
```
Couplé à Bean Validation (`@NotBlank`, `@Size(max = 1000)`) dans `CommentRequest` et aux en-têtes `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'` et `X-Content-Type-Options: nosniff` dans `SecurityConfig`.

**Preuve après correction (`POST /api/tasks/1/comments` : balises HTML échappées en `&lt;b&gt;...&lt;/b&gt;` + en-têtes CSP) :**

![F-08 après correction — Échappement HTML et en-têtes CSP](./captures/f08-after.png)

---

### 2.9 Correction F-10 : Rate limiting, pagination et journalisation d'audit

- **Rate limiting :** `RateLimitFilter.java` limite les requêtes par IP sur `/api/auth/**` (20 requêtes/minute par défaut) et renvoie `429 Too Many Requests`.
- **Pagination :** `GET /api/tasks` utilise `PageRequest.of(safePage, safeSize)` avec un plafond strict de 100 éléments par page.
- **Journalisation d'audit :** les événements `REGISTER`, `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `TASK_CREATE`, `TASK_DELETE`, `TASK_ACCESS_DENIED`, `ADMIN_LIST_USERS` et `RGPD_ACCOUNT_ERASED` sont journalisés via SLF4J sans jamais écrire de mot de passe ni de jeton.

**Preuve après correction (`POST /api/auth/login` au-delà de 20 tentatives -> `429 Too Many Requests`) :**

![F-10 après correction — Blocage 429 Too Many Requests](./captures/f10-after.png)

---

## 3. Durcissements additionnels issus de la revue de sécurité

Au-delà des 10 vulnérabilités initiales (`F-01` à `F-10`), les renforcements suivants ont été intégrés dans `api-taches-etudiants-secure` :

1. **Isolation des secrets et profils (`DataInitializer.java`, `application.properties`, `.env.example`) :** `DataInitializer` est restreint à `@Profile({"dev", "test"})` avec mots de passe externalisés (`app.seed.*` dans `application-dev.properties` et `application-test.properties`). `spring.datasource.password=${DB_PASSWORD}` ne comporte aucun mot de passe de repli, et `.env.example` place `JWT_SECRET=A_REMPLACER` (< 32 octets) pour déclencher un fail-fast immédiat si copié tel quel.
2. **Validation JWT renforcée (`JwtUtil.java`, `JwtAuthenticationFilter.java`) :** vérification explicite de l'algorithme `HS256` dans l'en-tête JWS (`SignatureAlgorithm.HS256.getValue().equals(jws.getHeader().getAlgorithm())`) et contrôle de correspondance `claims.get("userId", Long.class).equals(user.getId())` empêchant la réutilisation d'un ancien jeton après effacement RGPD et réinscription du même `username`.
3. **Validation d'entrées et cohérence XSS (`RegisterRequest`, `LoginRequest`, `Task`, `Comment`, `TaskController`) :** expression régulière stricte sur `username` (`^[a-zA-Z0-9._-]{3,50}$`), borne `@Size(max = 72)` sur les mots de passe (limite réelle BCrypt), échappement HTML sur `TaskController.search` pour rester cohérent avec `create` (ex. recherche contenant des apostrophes), et colonnes élargies (`Task.title` 900, `Task.description` 12000, `Comment.content` 6000).
4. **Défense contre l'oracle temporel et l'injection de logs (`AuthController.java`) :** normalisation `trim()` avant recherche d'unicité sur `register`, vérification BCrypt sur une empreinte factice en cas d'utilisateur inexistant sur `login`, et suppression des caractères `\r`/`\n` avant journalisation de `AUDIT LOGIN_FAILURE`.
5. **Gestion d'erreurs HTTP normée (`GlobalExceptionHandler.java`) :** mappage explicite vers `400 Bad Request` (`HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`, `MissingServletRequestParameterException`), `405 Method Not Allowed` (`HttpRequestMethodNotSupportedException`) et `409 Conflict` (`DataIntegrityViolationException`).
6. **Durcissement des filtres, CORS et audit (`RateLimitFilter`, `SecurityConfig`, `UserController`, `CommentController`) :** utilisation de `getServletPath()`, purge des seaux expirés et plafond mémoire à 10 000 IPs dans `RateLimitFilter`, encodage `UTF-8` explicite sur les réponses JSON des filtres, `allowCredentials(false)` sur CORS, protection contre la suppression du dernier compte `ADMIN`, journalisation de `userId` uniquement sur `AUDIT RGPD_ACCOUNT_ERASED` et ajout de `AUDIT COMMENT_ACCESS_DENIED`.

---

## 4. Conformité RGPD et hygiène logicielle

Le rapport complet de conformité RGPD (registre des traitements incluant IPs et logs SLF4J, bases légales, durées de conservation chiffrées, analyse des risques et droits Art. 15-17) est disponible dans **[rgpd.md](./rgpd.md)**.

Synthèse des mesures techniques :

| Donnée personnelle | Stockage | Qui y accède | Mesures mises en place |
| :--- | :--- | :--- | :--- |
| `username`, `email` | Table `users` (H2) | Titulaire du compte et `ADMIN` authentifié | Minimisation via `UserResponse`, accès protégé par JWT + contrôle `id == currentUser.id`. |
| `password` (empreinte) | Table `users` (H2) | Serveur uniquement (vérification login) | Hachage BCrypt coût 12 avec sel unique, `@JsonIgnore`, jamais exposé ni journalisé. |
| Contenu `tasks` et `comments` | Tables `tasks`, `comments` | Propriétaire de la tâche et `ADMIN` | Contrôle de propriété strict, échappement HTML, suppression en cascade. |

- **Droit à l'effacement (Article 17 RGPD) :** implémenté via `DELETE /api/users/me` dans [`UserController.java`](../../api-taches-etudiants-secure/src/main/java/com/mundiapolis/taches/web/UserController.java). L'appel supprime transactionnellement les commentaires de l'utilisateur, les commentaires rattachés à ses tâches, ses tâches puis son compte (sauf dernier `ADMIN`), rendant immédiatement caduc tout jeton JWT précédemment émis.
- **Hygiène logicielle :** aucun secret codé en dur dans le code ou `application.properties` (modèle fourni dans [`.env.example`](../../api-taches-etudiants-secure/.env.example)), `.gitignore` strict à la racine, stack traces désactivées, CORS restreint, console H2 désactivée.

---

## 5. Lancement et vérification du projet corrigé

Pour démarrer l'API sécurisée en local depuis [`api-taches-etudiants-secure`](../../api-taches-etudiants-secure) :

```bash
cd api-taches-etudiants-secure

# 1. Definir les variables d'environnement requises (sans secret en dur)
export JWT_SECRET="$(openssl rand -base64 32)"
export DB_PASSWORD="mot-de-passe-local-fort"

# 2. Executer la suite automatisee de securite et non-regression (profil test)
./mvnw test

# 3. Demarrer l'API securisee sur le port 8080 avec les comptes de demonstration (profil dev)
./mvnw spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=dev"
```

La classe [`SecurityAndNonRegressionTest.java`](../../api-taches-etudiants-secure/src/test/java/com/mundiapolis/taches/SecurityAndNonRegressionTest.java) vérifie automatiquement :
- le scénario nominal complet (inscription, connexion, création de tâche, ajout de commentaire, suppression de compte RGPD) ;
- le rejet de réutilisation d'un ancien JWT après suppression de compte RGPD et réinscription avec le même `username` ;
- la protection contre la suppression du dernier compte `ADMIN` (`400 Bad Request`) ;
- le rejet des accès anonymes et de `/h2-console` ;
- le rejet de l'en-tête falsifié `X-Role: ADMIN` ;
- le blocage des IDOR sur tâches et profils (`403 Forbidden`) ;
- la paramétrisation de `/api/tasks/search` (y compris avec apostrophe comme `l'examen`), le rejet d'un `username` contenant `<script>`, le renvoi `400 Bad Request` sur JSON malformé et l'échappement HTML sur les commentaires ;
- l'unicité du sel BCrypt, le rejet strict des anciens hash MD5, la présence du claim `exp` dans les JWT et l'absence du champ `password` dans toutes les réponses JSON.
