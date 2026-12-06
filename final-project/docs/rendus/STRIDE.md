# Modélisation des menaces STRIDE — API Tâches Étudiants

| Métadonnée | Valeur |
| :--- | :--- |
| **Jalon** | Jalon 1 (J1) — Modélisation des menaces |
| **Auditeur** | Youssef Fellah (`ind4x_`) |
| **Développeur** | Youssef Fellah (`ind4x_`) |
| **Qualité & Conformité** | Youssef Fellah (`ind4x_`) |
| **Périmètre** | [`api-taches-etudiants`](../../api-taches-etudiants) (Spring Boot 3.3.4 / H2) |

Ce document constitue le livrable du **Jalon 1 (J1)** pour le projet intégrateur DevSecOps. Il présente une cartographie fidèle au code réel de l'application [`api-taches-etudiants`](../../api-taches-etudiants), le tableau complet des menaces selon la méthodologie **STRIDE**, ainsi que leur priorisation (`Impact x Probabilité`) guidant l'audit dynamique du Jalon 2.

---

## 1. Schéma d'architecture honnête (DFD) et frontières de confiance

Le diagramme de flux de données (DFD) ci-dessous représente l'application telle qu'elle s'exécute réellement sur le port `8080`, sans supposer de mécanismes de sécurité absents du code source. Il s'appuie sur quatre symboles standard (entité externe, processus, stockage, flux de données) et matérialise les deux frontières de confiance où les données changent de niveau de contrôle.

![Schéma DFD et frontières de confiance de l'API Tâches Étudiants](./schema-stride-dfd.svg)

### Inventaire des composants et frontières

Le périmètre audité se découpe en trois zones séparées par deux frontières critiques :

- **Entités externes (zone non fiable) :** les clients HTTP (étudiants, navigateurs, outils d'audit ou attaquants) et les opérateurs accédant aux routes d'administration ou de débogage.
- **Frontière de confiance 1 (Réseau externe -> JVM Spring Boot, port 8080) :** toutes les requêtes transitent en HTTP clair, avec une politique CORS ouverte (`@CrossOrigin(origins = "*")`) sur l'ensemble des contrôleurs et sans aucun filtre d'authentification vérifiant les jetons JWT.
- **Processus applicatifs :** les cinq contrôleurs REST (`AuthController`, `TaskController`, `CommentController`, `UserController`, `AdminController`), les utilitaires `JwtUtil` et `PasswordUtil`, ainsi que la console web `/h2-console` activée par configuration.
- **Frontière de confiance 2 (Couche applicative -> Stockage interne) :** sépare le code Java des accès JDBC/SQL vers la base H2 en mémoire (`tachesdb`) et de la lecture des secrets dans `application.properties`.
- **Stockages :** la base H2 en mémoire contenant les tables `users`, `tasks` et `comments`, et les fichiers de configuration embarquant `jwt.secret` en clair et les identifiants `sa` (mot de passe vide). Aucun journal d'audit persistant n'existe dans l'état actuel.

---

## 2. Tableau des menaces de référence (STRIDE)

Chaque menace ci-dessous est rattachée à un composant réel du code source, formulée comme un scénario d'attaque concret avec son impact, et associée à une première parade technique.

| Lettre | Composant | Scénario de menace | Première parade |
| :--- | :--- | :--- | :--- |
| **S** | API (`AuthController` / `JwtUtil`) | Un attaquant réutilise indéfiniment un JWT volé (aucune date d'expiration `exp`), ou forge des jetons valides grâce à la clé `jwt.secret` codée en dur dans `application.properties`. Plus grave encore, `JwtUtil.getUsername()` n'étant jamais appelé, un client usurpe n'importe quel étudiant en fournissant simplement un `userId` arbitraire dans `POST /api/tasks` ou `POST /api/tasks/{id}/comments`. | Externaliser le secret JWT dans une variable d'environnement, imposer une expiration courte (`exp`), et ajouter un filtre d'authentification vérifiant systématiquement le jeton pour en extraire l'utilisateur courant. |
| **S** | API / Base H2 (`PasswordUtil`) | Les mots de passe sont hachés avec `MD5` sans sel cryptographique. Dès qu'une empreinte fuite (réponse JSON ou SQLi), un attaquant retrouve le mot de passe en clair via des tables arc-en-ciel et usurpe le compte d'un étudiant ou de `admin`. | Remplacer `MD5` par `BCryptPasswordEncoder` (facteur de coût >= 12) ou Argon2 avec sel unique automatique, et prévoir la migration des comptes existants. |
| **T** | API / Base H2 (`TaskController`) | Sur `GET /api/tasks/search?title=`, l'entrée utilisateur est concaténée directement dans une requête SQL native (`entityManager.createNativeQuery`). Un attaquant injecte une clause `UNION SELECT` ou des commandes SQL pour lire ou altérer la base `tachesdb`. | Remplacer la requête native concaténée par une requête dérivée Spring Data JPA (`findByTitleContainingIgnoreCase`) ou une requête JPQL paramétrée. |
| **T** | API (`CommentController`) | `POST /api/tasks/{id}/comments` enregistre le champ `content` tel quel en base sans filtrage ni échappement. Un attaquant injecte une charge HTML/JavaScript malveillante (XSS stocké) qui s'exécute dans le navigateur des autres étudiants consultant la tâche. | Valider strictement les entrées, assainir ou rejeter le HTML non autorisé côté serveur, et imposer l'encodage contextuel à l'affichage avec une politique CSP. |
| **T** | API (`TaskController`) | En l'absence de contrôle de propriété (IDOR/BOLA), tout utilisateur non authentifié supprime les tâches d'un autre étudiant via `DELETE /api/tasks/{id}` en itérant sur les identifiants numériques. | Vérifier sur chaque opération d'écriture ou de suppression que `task.getOwner().getId()` correspond à l'utilisateur authentifié (ou au rôle `ADMIN`). |
| **R** | API (`AuthController`, `TaskController`, `AdminController`) | Aucun événement sensible (échecs de connexion, suppressions de tâches, accès administrateur) n'est journalisé. Un étudiant ou un attaquant peut supprimer des données ou consulter l'annuaire puis contester son implication faute de preuve. | Mettre en place un journal d'audit structuré et horodaté (utilisateur issu du JWT, action, ressource ciblée, IP source, statut HTTP) sans y inclure de secrets ni de mots de passe. |
| **I** | API (`AuthController`, `UserController`, `TaskController`) | Les contrôleurs sérialisent directement l'entité JPA `User` dans les réponses JSON (`POST /api/auth/login`, `GET /api/users/{id}`, ainsi que les objets `owner` et `author` imbriqués), exposant publiquement les emails, rôles et empreintes MD5. | Introduire des DTO dédiés (`UserResponseDTO`, `TaskResponseDTO`, `CommentResponseDTO`) ne renvoyant que les champs strictement nécessaires (minimisation RGPD). |
| **I** | Configuration (`application.properties`, Contrôleurs) | `server.error.include-stacktrace=always` et `include-message=always` divulguent les piles d'appels Java et erreurs SQL aux clients. En parallèle, `@CrossOrigin(origins = "*")` autorise tout site externe malveillant à interroger l'API depuis le navigateur d'une victime. | Passer `include-stacktrace` et `include-message` à `never` en production, gérer les erreurs via un `@ControllerAdvice` générique et restreindre CORS à une liste d'origines autorisées. |
| **D** | API / Base H2 en mémoire | Aucune limitation de débit (rate limiting), aucune pagination et aucune borne de taille ne protègent `/api/auth/register`, `/api/tasks`, `/api/tasks/{id}/comments` ou `/api/tasks/search`. Un script automatisé peut saturer la mémoire JVM de la base H2 embarquée (`jdbc:h2:mem:tachesdb`) jusqu'au déni de service. | Mettre en place un rate limiting par IP et par compte, imposer la pagination (`Pageable`) et borner la taille des champs via Bean Validation (`@Size`). |
| **E** | API (`AdminController`) | L'endpoint `GET /api/admin/users` vérifie uniquement la présence de l'en-tête HTTP `X-Role: ADMIN` contrôlé par le client. N'importe quel utilisateur anonyme ajoute cet en-tête pour obtenir les privilèges administrateur et extraire tous les comptes. | Supprimer la lecture de `X-Role`, extraire le rôle uniquement depuis les claims d'un JWT signé et vérifié côté serveur, et protéger `/api/admin/**` via Spring Security (`hasRole("ADMIN")`). |
| **E** | Console H2 Web (`/h2-console`) | La console d'administration H2 est activée (`spring.h2.console.enabled=true`) avec l'utilisateur `sa` sans mot de passe. Un attaquant atteignant le port `8080` obtient un accès SQL complet en lecture/écriture sur toute la base, voire une exécution de code sur l'hôte via les alias H2. | Désactiver la console H2 hors profil de développement local (`spring.h2.console.enabled=false`) et ne jamais exposer de compte de base de données sans mot de passe. |

---

## 3. Priorisation des risques (`Impact x Probabilité`)

Afin d'ordonner les vérifications dynamiques du Jalon 2 (Burp Suite) et les corrections du Jalon 3, chaque scénario est évalué selon deux axes notés de **1 (Faible)** à **4 (Critique)** :

- **Impact (1 à 4) :** 1 = gêne mineure, 2 = atteinte localisée, 3 = compromission de comptes ou données personnelles, 4 = compromission totale de la base, usurpation admin ou exécution de code.
- **Probabilité (1 à 4) :** 1 = exploitation complexe, 2 = nécessite des prérequis, 3 = exploitable facilement par un utilisateur authentifié, 4 = exploitable trivialement sans authentification.

Le score de risque correspond au produit `Impact x Probabilité` (sur 16) :

| Priorité | Lettre | Composant et menace résumée | Impact | Probabilité | Score | Niveau |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- |
| **P1** | **E** | `AdminController` — Élévation admin par en-tête `X-Role: ADMIN` | 4 | 4 | **16** | Critique |
| **P2** | **T** | `TaskController` — Injection SQL sur `GET /api/tasks/search` | 4 | 4 | **16** | Critique |
| **P3** | **E** | Console H2 — Accès direct `/h2-console` (`sa` sans mot de passe) | 4 | 4 | **16** | Critique |
| **P4** | **I** | `UserController` / `AuthController` — Fuite d'entités `User` (hash MD5 + emails) | 4 | 4 | **16** | Critique |
| **P5** | **S** | `AuthController` / `JwtUtil` — Absence de vérification JWT, secret en dur, sans `exp` | 4 | 4 | **16** | Critique |
| **P6** | **T** | `TaskController` — IDOR/BOLA sur lecture, création et suppression de tâches | 3 | 4 | **12** | Élevé |
| **P7** | **S** | `PasswordUtil` — Hachage MD5 sans sel (cassage immédiat après fuite) | 4 | 3 | **12** | Élevé |
| **P8** | **T** | `CommentController` — XSS stocké dans `POST /api/tasks/{id}/comments` | 3 | 4 | **12** | Élevé |
| **P9** | **I** | `application.properties` — Stack traces activées (`always`) et CORS `*` | 2 | 4 | **8** | Moyen |
| **P10** | **D** | API / Base H2 — Saturation mémoire sans rate limiting ni pagination | 3 | 2 | **6** | Moyen |
| **P11** | **R** | Ensemble API — Absence de journalisation d'audit des actions sensibles | 2 | 3 | **6** | Moyen |

### Plan d'audit priorisé pour le Jalon 2

L'audit dynamique avec Burp Suite ciblera en priorité les menaces de score **16** puis **12**, regroupées par famille de vulnérabilités :

1. **Contrôle d'accès et élévation de privilèges (`P1`, `P3`, `P6`) :** rejouer `GET /api/admin/users` avec `X-Role: ADMIN`, vérifier l'accessibilité de `/h2-console`, et tester les IDOR sur `GET/POST/DELETE /api/tasks` sans jeton.
2. **Injection SQL (`P2`) :** exploiter `GET /api/tasks/search?title=` via `UNION SELECT` pour confirmer l'extraction de la table `users`.
3. **Exposition de données et cryptographie (`P4`, `P7`, `P9`) :** vérifier la fuite des empreintes MD5 sur `GET /api/users/{id}` et `POST /api/auth/login`, tester le cassage d'un hash de `data.sql`, et provoquer une stack trace.
4. **Authentification et JWT (`P5`) :** inspecter la structure du jeton émis (absence de `exp`), forger un jeton avec la clé `jwt-secret-mundiapolis-2026-taches`, et confirmer l'absence de contrôle de signature côté endpoints.
5. **XSS stocké (`P8`) :** injecter une charge `<script>` ou `<img onerror=...>` dans `POST /api/tasks/{id}/comments` et vérifier sa restitution non encodée sur `GET /api/tasks/{id}/comments`.
