# Design decisions

- **Quarkus.** Fast start-up and low memory suit a scoring service that sits in the payment path; the
  extensions cover REST, ORM, validation, security, OpenAPI, health and metrics without extra glue.
- **Logistic regression, trained in Python and run in pure Java.** Coefficients are exported to JSON and
  loaded at start-up: scoring takes well under a millisecond, there is no Python at runtime, and every score
  can be explained as per-feature contributions.
- **Thresholds from score distributions, not 0.5.** The model is trained with balanced class weights, so raw
  probabilities run high. REVIEW at 70 holds about 6% of legitimate traffic and catches about 81% of fraud;
  BLOCK at 90 stops about 1% of legitimate traffic. Both are configuration.
- **Rules and model as independent signals:** `risk = 1 - (1 - p) x product(1 - rule weight)`. Rules cover known
  patterns with an exact, auditable trigger (velocity, elderly-scam transfer, takeover from abroad); a rule
  can only raise the risk, and the score stays within 0-100.
- **Idempotency by key plus request hash.** A retry with the same key and body returns the stored result; the
  same key with a different body is rejected (`409 IDEMPOTENCY_KEY_REUSED`); a transaction reference can be
  scored only once.
- **H2 in PostgreSQL mode for dev and tests, PostgreSQL in production.** The project runs and tests with no
  external services; all SQL is written to run on both. In dev mode every restart gets a fresh database.
- **HTTP Basic with embedded demo users** keeps the demo self-contained. A real deployment would use OIDC
  (for example Keycloak through `quarkus-oidc`).
- **Optimistic locking on review cases** so two analysts cannot both decide the same case.
