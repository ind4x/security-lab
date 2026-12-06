# Projet Intégrateur DevSecOps : Audit, Remédiation & Hardening

Ce projet constitue le projet intégrateur semestriel du module **Sécurité des SI et Cybersécurité** (3ACI INFO GL / 5e année Génie Logiciel, Université Mundiapolis). Il s'articule autour d'une démarche d'ingénierie DevSecOps appliquée à un service web réel : **auditer** une architecture vulnérable existante, **corriger** les failles sans régression fonctionnelle, et **prouver** l'éradication des vulnérabilités au moyen de tests reproductibles.

---

## Structure du Projet

```text
api-taches-etudiants/
├── api-taches-etudiants/              # Application vulnérable d'origine (Spring Boot 3.3.4, conservée intacte)
│   ├── pom.xml                        # Descripteur de dépendances Maven
│   ├── src/main/java/                 # Code source Java initial
│   └── src/main/resources/            # Configuration initiale (application.properties, data.sql)
├── api-taches-etudiants-secure/       # Application corrigée et durcie (Jalon 3)
│   ├── .env.example                   # Modèle de variables d'environnement requises
│   ├── pom.xml                        # Dépendances Spring Security + Validation + JJWT
│   ├── src/main/java/                 # Code sécurisé (filtres JWT/RateLimit, DTOs, BCrypt, RGPD)
│   ├── src/main/resources/            # Configuration sécurisée et profil dev
│   └── src/test/                      # Suite de tests automatisés de sécurité et non-régression
├── docs/
│   ├── architecture.md                # Dossier technique d'architecture et cartographie initiale
│   ├── projet-integrateur-devsecops.docx # Cahier des charges officiel du projet
│   └── rendus/
│       ├── STRIDE.md                  # Jalon 1 : Modélisation des menaces STRIDE
│       ├── schema-stride-dfd.svg      # Jalon 1 : Schéma DFD et frontières de confiance
│       ├── report.md                  # Jalon 2 : Rapport d'audit de sécurité (F-01 à F-10)
│       ├── correction.md              # Jalon 3 : Dossier de remédiation et durcissement
│       └── rgpd.md                    # Jalon 3 : Rapport de conformité RGPD
├── .gitignore                         # Règles d'exclusion Git (target/, .env, IDE, logs)
└── README.md                          # Guide de référence et synthèse du projet
```

---

## Application Cible : API Tâches Étudiants

L'application **API Tâches** est un service backend RESTful de gestion collaborative de tâches académiques pour étudiants comprenant :
- **Authentification & Gestion d'identité :** Inscription, connexion, génération et validation de jetons d'accès JWT (`HS256`, expiration 1h).
- **Cycle de vie des tâches :** Création, consultation paginée, recherche textuelle paramétrée et suppression de tâches.
- **Espace collaboratif :** Ajout et lecture de commentaires rattachés à une tâche.
- **Administration & RGPD :** Consultation de l'annuaire utilisateurs (`ROLE_ADMIN`) et droit à l'effacement (`DELETE /api/users/me`).

---

## Modélisation des Menaces (STRIDE) & Matrice OWASP Top 10

| Faille OWASP | Composant / Fichier | Emplacement | Vulnérabilité & Risque | Remédiation DevSecOps |
| :--- | :--- | :--- | :--- | :--- |
| **A03:2021 - Injection** | `TaskController.java` | `GET /api/tasks/search` | Concaténation SQL directe dans `createNativeQuery` | Requêtes dérivées Spring Data JPA paramétrées |
| **A01:2021 - Broken Access Control (BOLA/IDOR)** | `TaskController.java` | `GET/POST/DELETE /api/tasks/{id}` | Absence de vérification du propriétaire face au porteur du jeton | Contrôle systématique `owner.id == currentUser.id` (ou `ADMIN`) |
| **A01:2021 - Broken Access Control** | `AdminController.java` | `GET /api/admin/users` | Vérification de rôle basée sur l'en-tête client arbitraire `X-Role: ADMIN` | Suppression de `X-Role` et protection Spring Security `hasRole("ADMIN")` |
| **A02:2021 - Cryptographic Failures** | `PasswordUtil.java` | Algorithme MD5 | Hachage obsolète `MD5` sans sel cryptographique | Migration vers `BCryptPasswordEncoder(12)` avec sel unique et invalidation MD5 |
| **A07:2021 - Identification & Auth Failures** | `JwtUtil.java` | Signature & cycle de vie | Clé secrète en dur, absence d'expiration (`exp`) et de filtre de vérification | Clé externalisée (`JWT_SECRET` >= 256 bits), `HS256` vérifié, expiration à 1h, contrôle `userId` |
| **A03:2021 - Injection (Stored XSS)** | `CommentController.java`, `TaskController.java` | `/comments`, `/tasks` | Stockage brut de contenu HTML/JavaScript sans filtrage | Bean Validation, échappement HTML (`HtmlUtils.htmlEscape`) et en-tête CSP |
| **A01:2021 - Sensitive Data Exposure** | `AuthController.java`, `UserController.java` | Réponses JSON | Sérialisation directe de l'entité `User` incluant l'empreinte de mot de passe | Introduction de DTOs (`UserResponse`, `TaskResponse`, `CommentResponse`) et `@JsonIgnore` |
| **A05:2021 - Security Misconfiguration** | `application.properties` | Configuration globale | Console `/h2-console` active (`sa` sans mot de passe), stack traces `always`, CORS `*` | Console H2 désactivée, `include-stacktrace=never`, CORS sur liste blanche |

---

## Instructions de Lancement

### Prérequis

- **Java Development Kit (JDK) :** Version 17 ou supérieure (`java -version`)
- **Maven :** Version 3.8+ (ou utilisation du wrapper `./mvnw` inclus)
- **Outil d'audit HTTP :** Burp Suite Community Edition ou cURL

### Démarrage de l'API sécurisée (`api-taches-etudiants-secure`)

```bash
cd api-taches-etudiants-secure

# Variables d'environnement obligatoires
export JWT_SECRET="$(openssl rand -base64 32)"
export DB_PASSWORD="mot-de-passe-local-fort"

# Exécution de la suite automatisée de sécurité et non-régression
./mvnw test

# Démarrage sur le port 8080 (profil dev pour activer les comptes de démonstration)
./mvnw spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=dev"
```

### Démarrage de l'API vulnérable d'origine (`api-taches-etudiants`, pour audit J2)

```bash
cd api-taches-etudiants
./mvnw spring-boot:run
```

Le service démarre par défaut sur le port **8080** :
- **Point de terminaison :** `http://localhost:8080`
- **Base de données intégrée :** H2 en mémoire (`jdbc:h2:mem:tachesdb`)

---

## Documentation et Livrables

- **[Jalon 1 — Modélisation des menaces STRIDE](./docs/rendus/STRIDE.md)** et **[Schéma DFD](./docs/rendus/schema-stride-dfd.svg)**
- **[Jalon 2 — Rapport d'audit de sécurité](./docs/rendus/report.md)**
- **[Jalon 3 — Dossier de remédiation et durcissement](./docs/rendus/correction.md)**
- **[Jalon 3 — Rapport de conformité RGPD](./docs/rendus/rgpd.md)**
- **[Dossier Technique & Architecture](./docs/architecture.md)**
- **[Cahier des Charges Officiel](./docs/projet-integrateur-devsecops.docx)**

---

## Pile Technologique

- **Langage :** Java 17 (LTS)
- **Framework Backend :** Spring Boot 3.3.4 (Spring MVC, Spring Data JPA, Bean Validation)
- **Sécurité & Chiffrement :** Spring Security 6, JJWT 0.11.5 (`HS256`), BCrypt (coût 12)
- **Persistance :** Hibernate ORM 6, H2 Database (en mémoire)
- **Build & Tests :** Apache Maven (`./mvnw`), JUnit 5, Spring MockMvc

---

## Author

- **Author:** Youssef Fellah ([ind4x_](https://github.com/ind4x))
- **Institution:** Mundiapolis University, Engineering Cycle
