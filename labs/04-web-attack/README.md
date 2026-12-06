# Lab 04: Web Attack Synthesis on OWASP Juice Shop

This laboratory investigates web application exploitation and remediation using OWASP Juice Shop. It focuses on authentication bypass and targeted account takeover via SQL Injection (SQLi), client-side DOM Cross-Site Scripting (DOM XSS), causal chain analysis, and defensive remediation patterns for Node.js, Angular, and Spring Boot.

---

## Lab Structure

The directory contains the course assignment, the technical report with supporting screenshots, and the local OWASP Juice Shop source directory.

```text
04-web-attack/
├── README.md                              # Laboratory overview and running instructions
├── docs/
│   ├── Atelier Juice Shop.docx            # Official laboratory assignment and guidelines
│   └── report/
│       ├── compte-rendu-s5.md             # Full technical write-up and remediation synthesis
│       ├── report.pdf                     # Exported PDF report
│       └── *.png                          # Exploitation and validation screenshots
└── juice-shop/                            # Local OWASP Juice Shop application directory
```

---

## Challenges Covered

The following table summarizes the three OWASP Juice Shop challenges documented in the report.

| Challenge | Vulnerability Class | Target Surface | Core Remediation |
| :--- | :--- | :--- | :--- |
| **Login Admin** | SQL Injection (Auth Bypass) | `POST /rest/user/login` (`email` field) | Parameterized queries / ORM bound parameters |
| **Login Bender** | SQL Injection (Targeted Takeover) | `POST /rest/user/login` (`email` field) | Parameterized queries paired with BCrypt or Argon2id password verification |
| **DOM XSS** | Client-Side Cross-Site Scripting | `#/search?q=` (`[innerHTML]` sink) | Remove `bypassSecurityTrustHtml`, use Angular text interpolation `{{ searchValue }}`, enforce CSP |

---

## Running Instructions

### Prerequisites

- **Node.js & npm:** Required to build and run OWASP Juice Shop locally.

### Launch OWASP Juice Shop

From the `labs/04-web-attack/juice-shop` directory (once populated with the OWASP Juice Shop sources):

```bash
cd labs/04-web-attack/juice-shop
npm run build
npm start
```

For subsequent runs:

```bash
cd labs/04-web-attack/juice-shop
npm start
```

- **Application URL:** [http://localhost:3000](http://localhost:3000)
- **Score Board:** [http://localhost:3000/#/score-board](http://localhost:3000/#/score-board)

---

## Deliverables & References

- **[Laboratory Assignment (DOCX)](./docs/Atelier%20Juice%20Shop.docx)**
- **[Technical Write-Up (Markdown)](./docs/report/compte-rendu-s5.md)**
- **[Technical Report (PDF)](./docs/report/report.pdf)**

---

## Technology Stack

- **Target Application:** OWASP Juice Shop (Node.js, Express, Sequelize, SQLite, Angular)
- **Defensive Patterns:** Spring Boot `JdbcTemplate`, Angular template escaping, Content-Security-Policy (CSP)

---

## Author

- **Author:** Youssef Fellah ([ind4x_](https://github.com/ind4x))
- **Institution:** Mundiapolis University, Engineering Cycle
