package dev.galib.risklens.scoring;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** The stored result of scoring one transaction. Reasons are kept as a JSON array. */
@Entity
@Table(name = "assessments")
public class Assessment extends PanacheEntityBase {

    @Id
    public UUID id;

    @Column(name = "transaction_id", nullable = false, unique = true)
    public Long transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Decision decision;

    @Column(nullable = false)
    public int score;

    @Column(name = "model_score", nullable = false)
    public int modelScore;

    @Column(nullable = false, columnDefinition = "TEXT")
    public String reasons;

    @Column(name = "model_version", nullable = false)
    public String modelVersion;

    @Column(name = "latency_ms", nullable = false)
    public int latencyMs;

    @Column(name = "created_at", nullable = false)
    public OffsetDateTime createdAt;

    public static Assessment forTransaction(Long transactionId) {
        return find("transactionId", transactionId).firstResult();
    }
}
