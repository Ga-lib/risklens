# Known issues

- Two concurrent requests with the same new Idempotency-Key: the second fails on the primary key and returns 500
  instead of a clean replay. Fix: catch the constraint violation and re-read the stored result.
- Training data is synthetic; metrics show the pipeline works, not real-world performance.
- Amount ratio mixes currencies only per customer (each customer uses one currency in the demo).
- `mvn package` builds the prod profile, which expects PostgreSQL (DB_URL, DB_USER, DB_PASSWORD).
  For a self-contained run use `mvn quarkus:dev`.
