# Rapport de conformité RGPD — API Tâches Étudiants

| Métadonnée | Valeur |
| :--- | :--- |
| **Jalon** | Jalon 3 (J3) — Conformité RGPD & Hygiène logicielle |
| **Auditeur** | Youssef Fellah (`ind4x_`) |
| **Développeur** | Youssef Fellah (`ind4x_`) |
| **Qualité & Conformité** | Youssef Fellah (`ind4x_`) |
| **Périmètre** | [`api-taches-etudiants-secure`](../../api-taches-etudiants-secure) (Spring Boot 3.3.4 / H2) |

Ce document complète le dossier de remédiation ([correction.md](./correction.md)) en fournissant le registre des traitements de données à caractère personnel, les bases légales, les durées de conservation chiffrées, l'analyse des risques vie privée et les mécanismes techniques implémentés conformément au Règlement (UE) 2016/679 (RGPD).

---

## 1. Registre des traitements et cartographie des données personnelles

| Catégorie de données | Emplacement technique | Finalité du traitement | Base légale (RGPD) | Accès autorisés | Durée de conservation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Identifiant (`username`), adresse email (`email`), rôle (`role`) | Table `users` (base H2 `tachesdb`) | Création et gestion des comptes étudiants, authentification et contrôle d'accès | Art. 6.1.b (exécution du service académique) | Titulaire du compte (`GET /api/users/{id}`) et `ADMIN` authentifié (`GET /api/admin/users`) | Durée de vie active du compte ; suppression immédiate sur demande (`DELETE /api/users/me`), ou purge automatique après **12 mois** d'inactivité en production |
| Empreinte de mot de passe (`password`) | Table `users` (colonne `password`, BCrypt coût 12) | Vérification cryptographique de l'authentification | Art. 6.1.b (exécution du service) et Art. 32 (sécurité) | Serveur uniquement (`AuthController`, `PasswordUtil`) ; jamais sérialisé (`@JsonIgnore`, DTOs) | Identique au compte utilisateur ; remplacée immédiatement lors d'un changement de mot de passe |
| Contenu des tâches (`title`, `description`, `done`, `owner_id`) | Table `tasks` (base H2) | Gestion personnelle des tâches académiques de l'étudiant | Art. 6.1.b (exécution du service) | Propriétaire de la tâche et `ADMIN` authentifié | Durée de vie de la tâche ou du compte ; effacement en cascade lors de `DELETE /api/users/me` |
| Contenu des commentaires (`content`, `task_id`, `author_id`) | Table `comments` (base H2) | Suivi collaboratif rattaché à une tâche | Art. 6.1.b (exécution du service) | Propriétaire de la tâche et `ADMIN` authentifié | Durée de vie de la tâche ou du compte ; effacement en cascade lors de `DELETE /api/users/me` |
| Jeton d'authentification JWT (`sub`, `userId`, `role`, `iat`, `exp`) | Mémoire client uniquement (stateless, non stocké côté serveur) | Maintien de session stateless sécurisée | Art. 6.1.b (exécution du service) | Client porteur et filtre serveur `JwtAuthenticationFilter` | **1 heure** (`3600000 ms`, configurable via `JWT_EXPIRATION_MS`) ; invalidé immédiatement côté serveur dès la suppression du compte (`userId` vérifié en base) |
| Adresse IP source des requêtes `/api/auth/**` | Mémoire vive JVM uniquement (`RateLimitFilter.buckets`, `ConcurrentHashMap` plafonnée à 10 000 IPs) | Prévention des attaques par force brute et déni de service | Art. 6.1.f (intérêt légitime : sécurité du système) | Processus JVM uniquement (aucune persistance disque ni exposition API) | **60 secondes** glissantes (`WINDOW_MS = 60_000 ms`), purgées automatiquement hors fenêtre et vidées à l'arrêt de la JVM |
| Journaux d'audit applicatifs (`AUDIT ...`) | Flux SLF4J (sortie standard / collecteur de logs en production) | Traçabilité de sécurité, détection d'intrusion et non-répudiation | Art. 6.1.f (intérêt légitime : sécurité et audit) | Équipe d'exploitation / sécurité uniquement | **90 jours** glissants en production (rotation et purge automatisées ; maximum légal recommandé de 6 mois pour les logs de sécurité) |

---

## 2. Minimisation des données (Privacy by Design — Art. 5.1.c & Art. 25)

Avant remédiation (`api-taches-etudiants`), les contrôleurs sérialisaient directement les entités JPA `User`, `Task` et `Comment`, exposant publiquement les adresses email, les rôles et les empreintes MD5 de tous les utilisateurs.

Les mesures suivantes garantissent la minimisation stricte dans `api-taches-etudiants-secure` :
1. **DTOs de sortie dédiés :** `UserResponse` (`id`, `username`, `email`, `role`), `TaskResponse` (`id`, `title`, `description`, `done`, `ownerId`, `ownerUsername`) et `CommentResponse` (`id`, `content`, `taskId`, `authorId`, `authorUsername`) remplacent toute exposition directe d'entité JPA. Les réponses de tâches et commentaires ne divulguent plus l'adresse email ni le rôle du propriétaire/auteur.
2. **Défense en profondeur sur `User.password` :** annotation `@JsonIgnore` en complément des DTOs, garantissant qu'aucune empreinte ne peut fuiter en JSON.
3. **Minimisation dans les journaux SLF4J :** aucun mot de passe, aucun jeton JWT et aucune adresse email ne sont jamais journalisés. Lors de l'effacement d'un compte (`AUDIT RGPD_ACCOUNT_ERASED`), seul l'identifiant technique `userId` est consigné afin d'éviter la persistance du `username` dans les journaux après exercice du droit à l'oubli. Les noms d'utilisateur saisis lors d'un échec de connexion sont nettoyés des caractères `\r` et `\n` avant journalisation (prévention de l'injection de logs).

---

## 3. Exercice des droits des personnes (Articles 15 à 17 RGPD)

| Droit RGPD | Implémentation technique dans `api-taches-etudiants-secure` | Comportement et garanties |
| :--- | :--- | :--- |
| **Droit d'accès (Art. 15)** | `GET /api/users/{id}`, `GET /api/tasks`, `GET /api/tasks/{id}/comments` | Chaque étudiant authentifié consulte son propre profil, ses tâches et les commentaires associés. L'accès au profil ou aux données d'un autre utilisateur est bloqué (`403 Forbidden`). |
| **Droit de rectification (Art. 16)** | Périmètre fonctionnel académique (création/suppression) | L'API ne stocke que des données minimales ; en production, un endpoint `PATCH /api/users/me` authentifié permettra la mise à jour autonome de l'email et du mot de passe. |
| **Droit à l'effacement / Droit à l'oubli (Art. 17)** | `DELETE /api/users/me` (`UserController.deleteOwnAccount`) | Suppression atomique (`@Transactional`) dans l'ordre d'intégrité référentielle : 1) commentaires rédigés par l'utilisateur, 2) commentaires rattachés à ses tâches, 3) tâches de l'utilisateur, 4) compte `User`. |

### Garanties spécifiques sur le droit à l'effacement (`DELETE /api/users/me`)
- **Révocation immédiate du jeton JWT :** à chaque requête, `JwtAuthenticationFilter` vérifie non seulement la signature `HS256` et l'expiration, mais aussi l'existence du compte en base **et** l'égalité stricte `claims.get("userId", Long.class).equals(user.getId())`. Ainsi, même si un tiers se réinscrit ultérieurement avec le même `username`, l'ancien jeton JWT du compte supprimé reste définitivement rejeté (`401 Unauthorized`).
- **Continuité d'administration :** la suppression du dernier compte portant le rôle `ADMIN` est bloquée (`400 Bad Request`) afin d'éviter tout verrouillage irréversible de la plateforme.

---

## 4. Analyse des risques vie privée et mesures de sécurité (Art. 32)

| Risque identifié | Situation initiale (`api-taches-etudiants`) | Mesure de réduction implémentée (`api-taches-etudiants-secure`) | Risque résiduel |
| :--- | :--- | :--- | :--- |
| **Collecte non autorisée d'emails et d'empreintes** | `GET /api/users/{id}` et `GET /api/admin/users` (via `X-Role: ADMIN`) ouverts sans authentification | Authentification JWT obligatoire, RBAC Spring Security (`hasRole("ADMIN")`), DTOs sans champ `password` | Faible |
| **Compromission des mots de passe** | Hachage MD5 sans sel (`PasswordUtil.java`) | Migration vers `BCryptPasswordEncoder(12)` avec sel unique, rejet strict des anciens hash MD5, borne d'entrée à 72 caractères, protection contre l'oracle temporel au login | Faible |
| **Exfiltration via SQLi ou console DB** | Concaténation SQL sur `/search` et `/h2-console` ouverte avec `sa` sans mot de passe | Requêtes dérivées Spring Data JPA paramétrées, console H2 désactivée (`spring.h2.console.enabled=false`), `anyRequest().denyAll()` | Faible |
| **Fuite de données dans les erreurs ou logs** | `include-stacktrace=always`, aucun filtre de logs | `include-stacktrace=never`, `GlobalExceptionHandler` normalisé (`400`/`405`/`409`/`500` génériques), logs d'audit sans données sensibles | Faible |
| **Exposition de secrets dans le code source** | `jwt.secret` en dur dans `application.properties`, mots de passe de démo dans `data.sql` | Externalisation obligatoire (`JWT_SECRET`, `DB_PASSWORD`) sans valeur de repli sensible, `DataInitializer` restreint à `@Profile({"dev", "test"})`, `.gitignore` strict | Faible |

---

## 5. Recommandations complémentaires pour un déploiement en production

Dans le cadre d'une mise en production réelle (hors maquette académique H2 en mémoire) :
1. **Chiffrement en transit (TLS 1.3) :** terminer HTTPS devant l'API Spring Boot (reverse proxy Nginx/Traefik avec HSTS activé).
2. **Base de données persistante chiffrée :** remplacer H2 en mémoire par PostgreSQL avec chiffrement au repos et sauvegardes chiffrées à durée de rétention bornée.
3. **Purge automatisée :** planifier une tâche périodique supprimant les comptes inactifs au-delà de 12 mois et appliquant la rotation à 90 jours sur les journaux SLF4J.
