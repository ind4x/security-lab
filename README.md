# Information Systems Security & Cybersecurity Lab

This repository hosts practical implementations, vulnerability assessments, penetration testing laboratories, and secure DevSecOps remediation architectures developed for the Information Systems Security and Cybersecurity curriculum at Mundiapolis University.

---

## Laboratory & Project Overview

The table below catalogs each laboratory environment and the DevSecOps integrator project contained in this repository.

| Laboratory / Project | Domain & Topic | Core Methodology | Primary Deliverables | Reference |
| :--- | :--- | :--- | :--- | :--- |
| **[00-dvwa](./labs/00-dvwa)** | Decoupled Web Security Testbed | Multi-container Docker Compose architecture, decoupled MariaDB 10.5 database backend, automated privilege initialization scripts | Isolated reproducible pentesting target with configurable security levels | [Lab Root](./labs/00-dvwa/README.md) |
| **[01-burpsuite](./labs/01-burpsuite)** | HTTP Proxy Interception & Request Tampering | Burp Suite Community proxying, TLS MITM interception via custom CA, parameter fuzzing via Repeater, client DOM & response manipulation | 11-page security report, parameter fuzzing matrices, response tampering proofs | [Lab Root](./labs/01-burpsuite/README.md)<br>[Report](./labs/01-burpsuite/docs/rapport_01_secutity.pdf) |
| **[02-php-intranet-devcorp](./labs/02-php-intranet-devcorp)** | Legacy Web Vulnerability Auditing & Hardening | Exploitation and remediation of 6 core PHP vulnerabilities (SQLi, IDOR, Path Traversal, Unrestricted File Upload, Auth Bypass, Command Injection) & PHP2Shell (CVE-2026-109618/109619) | Dual vulnerable/remediated Docker environments, exploit PoC scripts, remediation guide | [Lab Root](./labs/02-php-intranet-devcorp/README.md)<br>[Exploit Guide](./labs/02-php-intranet-devcorp/guide-exploitation.md)<br>[Remediation Guide](./labs/02-php-intranet-devcorp/guide-remediation.md) |
| **[03-sqli-dvwa](./labs/03-sqli-dvwa)** | SQL Injection (SQLi) & Database Hardening | End-to-end SQLi exploitation on DVWA (in-band tautologies, UNION extraction, schema discovery, boolean and time-based blind inference, sqlmap automation) and PDO defense in depth | 22-page engineering report, Dockerized decoupled environment, password cryptanalysis | [Lab Root](./labs/03-sqli-dvwa/README.md)<br>[Report](./labs/03-sqli-dvwa/docs/report.pdf) |
| **[04-web-attack](./labs/04-web-attack)** | Web Attack Synthesis on OWASP Juice Shop | Authentication bypass and targeted account takeover via SQLi, client-side DOM XSS exploitation, causal chain analysis, and Angular/Spring Boot remediation | Technical write-up, PDF report, exploitation screenshots, local Juice Shop setup | [Lab Root](./labs/04-web-attack/README.md)<br>[Write-Up](./labs/04-web-attack/docs/report/compte-rendu-s5.md)<br>[Report](./labs/04-web-attack/docs/report/report.pdf) |
| **[api-taches-etudiants](./projects/api-taches-etudiants)** | DevSecOps Integrator: Spring Boot API Hardening | Threat modeling (STRIDE), full OWASP Top 10 vulnerability audit, migration from unsalted MD5 to BCrypt, BOLA/IDOR remediation, JWT hardening, GDPR compliance audit | Vulnerable and hardened Spring Boot REST APIs, architectural dossier, audit reports, security test suite | [Project Root](./projects/api-taches-etudiants/README.md)<br>[Architecture Dossier](./projects/api-taches-etudiants/docs/architecture.md) |

---

## Repository Structure

All practical laboratories are organized under `labs/` with zero-padded numeric prefixes, and the standalone DevSecOps integrator project lives under `projects/`.

```text
security-lab/
├── labs/
│   ├── 00-dvwa/                           # Shared decoupled DVWA + MariaDB Docker Compose setup
│   ├── 01-burpsuite/                      # HTTP proxy interception and request tampering report
│   ├── 02-php-intranet-devcorp/           # Vulnerable and remediated PHP intranet + PHP2Shell lab
│   ├── 03-sqli-dvwa/                      # End-to-end SQL injection lab on DVWA
│   └── 04-web-attack/                     # OWASP Juice Shop SQLi and DOM XSS synthesis lab
├── projects/
│   └── api-taches-etudiants/              # DevSecOps integrator project (vulnerable + secure Spring Boot APIs and docs)
├── .gitignore                             # Git exclusion rules across Java, PHP, Python, and Node.js
├── LICENSE                                # MIT License
└── README.md                              # Repository index and running instructions
```

---

## General Running Instructions

Follow the prerequisites and per-lab commands below to run each environment locally.

### Prerequisites

- **Docker & Docker Compose:** Containerized execution environments
- **Java Development Kit (JDK):** Version 17 or higher (`java -version`)
- **PHP:** Version 8.0 or higher with `pdo_sqlite` extension
- **Node.js & npm:** Required for OWASP Juice Shop (`labs/04-web-attack`)
- **Build Tool:** Apache Maven 3.8+ (or bundled `./mvnw`)
- **Security & Inspection Tools:** PortSwigger Burp Suite Community Edition, `sqlmap`, cURL, OpenSSL

### Setup and Environment

1. **Clone the repository:**
   ```bash
   git clone git@github.com:ind4x/security-lab.git
   cd security-lab
   ```

2. **Launch the DVWA Environment (Lab 00):**
   ```bash
   cd labs/00-dvwa
   docker compose up -d
   ```
   Navigate to [http://localhost:8080](http://localhost:8080) (`admin` / `password`).

3. **Launch the PHP Intranet Security Lab (Lab 02):**
   ```bash
   cd labs/02-php-intranet-devcorp
   docker build -t lab-php .
   docker run --rm -p 8000:8000 -p 8001:8001 --name lab-php lab-php
   ```
   - Vulnerable Target: [http://localhost:8000](http://localhost:8000)
   - Remediated Target: [http://localhost:8001](http://localhost:8001)

4. **Launch the SQL Injection Lab (Lab 03):**
   ```bash
   cd labs/03-sqli-dvwa/dvwa
   docker compose up -d
   ```
   Navigate to [http://localhost:8080](http://localhost:8080) (`admin` / `password`).

5. **Launch the OWASP Juice Shop Lab (Lab 04):**
   ```bash
   cd labs/04-web-attack/juice-shop
   npm run build
   npm start
   ```
   Navigate to [http://localhost:3000](http://localhost:3000).

6. **Launch the DevSecOps Spring Boot REST API (Project):**
   ```bash
   # Original vulnerable API
   cd projects/api-taches-etudiants/api-taches-etudiants
   ./mvnw spring-boot:run

   # Hardened API (requires JWT_SECRET and DB_PASSWORD environment variables)
   cd projects/api-taches-etudiants/api-taches-etudiants-secure
   export JWT_SECRET="$(openssl rand -base64 32)"
   export DB_PASSWORD="local-dev-password"
   ./mvnw spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=dev"
   ```
   Service starts at [http://localhost:8080](http://localhost:8080).

---

## Technology Stack

The laboratories and integrator project span the following frameworks, databases, and security tooling.

- **Application Frameworks:** Spring Boot 3.3.4 (Java 17), Apache HTTP, PHP 8.1, Node.js / Angular (OWASP Juice Shop)
- **Security & Cryptography:** Spring Security 6, JJWT, BCrypt, Argon2, SHA-256, OpenSSL
- **Database Systems:** MariaDB 10.5, SQLite3, H2 Database, Spring Data JPA / Hibernate
- **Auditing & Pentesting:** PortSwigger Burp Suite Community Edition, `sqlmap`, cURL, Docker Compose
- **Quality Assurance & DevOps:** STRIDE Threat Modeling, OWASP Top 10, Apache Maven, JUnit 5

---

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

---

## Author

- **Author:** Youssef Fellah ([ind4x_](https://github.com/ind4x))
- **Institution:** Mundiapolis University, Engineering Cycle
