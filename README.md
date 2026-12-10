# RiskLens

**Real-time transaction risk scoring with explainable decisions.**

RiskLens scores every payment, transfer or ATM withdrawal the moment it arrives and answers in about a
millisecond (on a laptop) with a decision (**APPROVE / REVIEW / BLOCK**), a 0–100 risk score and the reasons behind it.
Held transactions go to an analyst review queue, and every decision and analyst action is written to an
append-only audit log.

It targets the patterns that cost banks and their customers the most: account takeover from a new device
abroad, card testing bursts, money-mule transfers, and phone scams that pressure elderly customers into
large transfers to new payees.

![Analyst console: live decisions with the explanation for a blocked transfer](docs/img/dashboard.jpg)

## Live demo

**<https://risklens-67cu.onrender.com>** · sign in as `admin` / `admin-secret` and press **Run simulator**.
API docs: <https://risklens-67cu.onrender.com/q/swagger-ui>

Runs on a free hosting plan: after 15 minutes without visitors it sleeps, so the first request takes about
a minute to wake it, and the in-memory demo data starts empty each time. The first simulator run takes
around 30 seconds on the free plan's small CPU.

## Highlights

- **Hybrid scoring.** Hand-written business rules and a logistic-regression model work together. Rules
  catch known patterns with an exact, auditable trigger; the model weighs nine behavioural signals at once.
- **Every score is explained.** Each reason shows where it came from (`RULE` or `MODEL`), a plain-language
  message and how much it added. The model's reasons are the per-feature contributions, so nothing is a black box.
- **Production habits in the API.** `Idempotency-Key` header (safe retries, replay detection, key-reuse
  conflict), RFC 9457 problem responses with stable error codes, Bean Validation, role-based access,
  optimistic locking on review decisions, Flyway migrations, health checks, Prometheus metrics, OpenAPI.
- **Analyst console.** A dependency-free web UI served by the app: live KPIs, latest decisions with their
  explanations, and a review queue where analysts approve or block held transactions with a note.
- **Model trained offline, run in pure Java.** Python trains the model on synthetic data and exports its
  coefficients to JSON; the service loads them at start-up. No Python at runtime and no network hop.

## Tech stack

Java 17 · Quarkus 3.15 (RESTEasy Reactive, Hibernate ORM with Panache, Hibernate Validator,
SmallRye OpenAPI / Health, Micrometer) · PostgreSQL (H2 in PostgreSQL mode for dev and tests) · Flyway ·
JUnit 5 + RestAssured · Python (scikit-learn) for model training · vanilla HTML/CSS/JS console

## How a transaction is scored

```mermaid
flowchart TD
    A["POST /api/v1/transactions"] --> B{"Validate +<br/>idempotency check"}
    B -->|"same key, same body"| R["Return the stored result<br/>200 · Idempotent-Replay: true"]
    B -->|"new request"| C["Feature extraction<br/>customer's last 30 days"]
    C --> M["ML model<br/>logistic regression → probability p<br/>+ top contributing features"]
    C --> RU["Business rules → weight w<br/>HIGH_VELOCITY · ELDERLY_NEW_PAYEE_LARGE_TRANSFER<br/>AMOUNT_SPIKE · NEW_DEVICE_ABROAD · NIGHT_LARGE_TRANSFER"]
    M --> S["Hybrid score<br/>risk = 1 − (1 − p) · Π(1 − w)"]
    RU --> S
    S -->|"score ≥ 90"| BL["BLOCK"]
    S -->|"70 – 89"| RV["REVIEW"]
    S -->|"below 70"| AP["APPROVE"]
    RV --> Q["Analyst review queue"]
    BL --> P[("Save assessment + reasons<br/>audit event · metrics<br/>PostgreSQL / H2")]
    RV --> P
    AP --> P
```

Rules and the model are treated as independent signals, so a rule can only raise the risk and the score
stays between 0 and 100. Thresholds are configuration (`risklens.review-threshold`, `risklens.block-threshold`).

Real response from the demo (the blocked transfer in the screenshot above):

```json
{
  "assessmentId": "3341f00b-bb23-40c9-9e41-20d54949fca0",
  "transactionRef": "SIM-810A54AA-909F",
  "customerId": "C-1004",
  "amount": 90000,
  "currency": "BDT",
  "decision": "BLOCK",
  "score": 98,
  "modelScore": 94,
  "reasons": [
    { "code": "ELDERLY_NEW_PAYEE_LARGE_TRANSFER", "source": "RULE", "weight": 0.6,
      "message": "Large transfer to a new payee by a customer aged 75: confirm by phone before release" },
    { "code": "MODEL_NEW_PAYEE", "source": "MODEL", "weight": 0.37,
      "message": "First payment to this payee" },
    { "code": "MODEL_TX_LAST_HOUR", "source": "MODEL", "weight": 0.27,
      "message": "2 other transactions in the past hour" },
    { "code": "MODEL_LOG_AMOUNT_RATIO", "source": "MODEL", "weight": 0.25,
      "message": "Amount is 6.1x this customer's 30-day average" }
  ],
  "modelVersion": "lr-v1",
  "latencyMs": 1,
  "assessedAt": "2026-12-10T19:17:18.262833Z"
}
```

## Architecture

```mermaid
flowchart LR
    C[Payment system / Swagger] -->|HTTP Basic| R[REST resources<br/>validation · idempotency]
    A[Analyst console] -->|HTTP Basic| R
    R --> S[Services<br/>scoring · review · audit]
    M[[ML model JSON<br/>loaded at start-up]] --> S
    S --> P[Hibernate Panache]
    P --> D[(PostgreSQL / H2<br/>Flyway migrations)]
```

```mermaid
erDiagram
    CUSTOMERS ||--o{ TRANSACTIONS : makes
    TRANSACTIONS ||--|| ASSESSMENTS : "scored as"
    ASSESSMENTS ||--o| REVIEW_CASES : "held for"
    ASSESSMENTS ||--o{ IDEMPOTENCY_KEYS : "replayed by"
    ASSESSMENTS {
        string decision "APPROVE | REVIEW | BLOCK"
        int score "0-100"
        string reasons "rule and model reasons"
    }
    REVIEW_CASES {
        string status "PENDING | APPROVED | BLOCKED"
        long version "optimistic lock"
    }
```

All SQL runs on both PostgreSQL (production) and H2 in PostgreSQL mode (dev, tests and the live demo). The audit log is append-only and refers to transactions by their reference.

## Review queue and audit

![Review queue: held transactions with their reasons, approve or block with a note](docs/img/review-queue.jpg)

Analysts see held transactions oldest first. A decision records who made it, when, and the note, and it can
be made only once: a second decision returns `409 ALREADY_DECIDED`, and two analysts deciding at the same
moment are caught by optimistic locking (`409 CONCURRENT_UPDATE`). Every assessment and decision is in the
audit log (`GET /api/v1/audit?entityId=<transactionRef>`).

## API

![OpenAPI documentation](docs/img/api-docs.jpg)

| Method | Path | Role | Purpose |
|---|---|---|---|
| POST | `/api/v1/transactions` | client | Score a transaction (requires `Idempotency-Key`) |
| GET | `/api/v1/transactions/{ref}/assessment` | client, analyst | Stored decision for a transaction |
| GET | `/api/v1/reviews?status=PENDING` | analyst | Review queue |
| POST | `/api/v1/reviews/{id}/decision` | analyst | Approve or block a held transaction |
| GET | `/api/v1/audit?entityId=` | analyst | Audit trail for a transaction |
| GET | `/api/v1/stats` | analyst | Dashboard numbers |
| POST | `/api/v1/simulator/run?count=40` | admin | Generate realistic demo traffic |

Operations: `/q/health`, `/q/metrics` (Prometheus), `/q/swagger-ui`.

Errors use RFC 9457 problem details with a stable `code` (for example `VALIDATION_FAILED` with a
per-field `errors` map, `IDEMPOTENCY_KEY_REUSED`, `DUPLICATE_TRANSACTION`, `NOT_FOUND`).

## The model

`ml/train_model.py` generates 60,000 legitimate and 1,800 fraudulent transactions across four fraud
patterns, adds 0.5% label noise and trains a class-balanced logistic regression on standardised features.

| Metric (25% hold-out) | Value |
|---|---|
| ROC AUC | 0.90 |
| PR AUC | 0.50 |

At the default thresholds about 6% of legitimate traffic is held for review and 81% of fraud is caught
at REVIEW or above; about 1% of legitimate traffic would be blocked outright. The data is simulated, so these
numbers show that the pipeline works end to end, not how it would do on a real bank's traffic. Full report:
[`ml/metrics.md`](ml/metrics.md).

## Run it

Requirements: JDK 17+ and Maven 3.9+. No database or Docker needed for dev and tests.

```bash
mvn quarkus:dev
```

Open <http://localhost:8080>, sign in as `admin` / `admin-secret` and press **Run simulator**.
API docs: <http://localhost:8080/q/swagger-ui>.

Demo users (HTTP Basic, defined in `application.properties` for local use only):

| User | Password | Roles |
|---|---|---|
| client | client-secret | client (submits transactions) |
| analyst | analyst-secret | analyst (review queue, audit, stats) |
| admin | admin-secret | admin, analyst, client |

Production profile (`mvn package`, then run the jar) uses PostgreSQL:
`DB_URL`, `DB_USER`, `DB_PASSWORD`.

Docker (the image used by the live demo; in-memory database, port from `PORT`):

```bash
docker build -t risklens .
docker run -p 8080:8080 risklens
```

Retrain the model:

```bash
cd ml
pip install -r requirements.txt
python train_model.py      # writes src/main/resources/model/risk-model-v1.json
```

## Tests

```bash
mvn test
```

21 tests: REST contract and error codes, idempotency (replay, key reuse, duplicate references), security
roles, end-to-end scoring scenarios with real customer history (elderly-scam transfer, velocity burst,
normal spending), the review flow with audit records, and unit tests of the scorer (decisions, thresholds,
monotonicity, and a latency check of under 1 ms per score).

## Project layout

```
src/main/java/dev/galib/risklens/
├── transaction/   intake API, idempotency, persistence
├── features/      customer-history feature extraction
├── scoring/       rules, model, hybrid scorer, decisions
├── review/        analyst review queue
├── audit/         append-only audit log
├── stats/         dashboard numbers
├── simulator/     demo traffic generator
└── common/        RFC 9457 error handling
src/main/resources/
├── db/migration/  Flyway SQL (schema + demo customers)
├── model/         exported model coefficients
└── META-INF/resources/  analyst console
ml/                model training (Python)
docs/              design decisions, known limits, screenshots
```

See [`docs/decisions.md`](docs/decisions.md) for the reasoning behind the main design choices and
[`docs/known-issues.md`](docs/known-issues.md) for current limits.

## Author

Wakib · [github.com/Ga-lib](https://github.com/Ga-lib)
