package dev.galib.risklens.transaction;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Remembers which request an Idempotency-Key was used for, so client retries are safe. */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord extends PanacheEntityBase {

    @Id
    @Column(name = "idem_key")
    public String key;

    @Column(name = "request_hash", nullable = false, length = 64)
    public String requestHash;

    @Column(name = "assessment_id", nullable = false)
    public UUID assessmentId;

    @Column(name = "created_at", nullable = false)
    public OffsetDateTime createdAt;
}
