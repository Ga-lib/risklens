package dev.galib.risklens.transaction;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Entity
@Table(name = "transactions")
public class Transaction extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "transaction_ref", nullable = false, unique = true)
    public String transactionRef;

    @Column(name = "customer_id", nullable = false)
    public String customerId;

    @Column(nullable = false, precision = 14, scale = 2)
    public BigDecimal amount;

    @Column(nullable = false, length = 3)
    public String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public TransactionType type;

    @Column(name = "payee_id")
    public String payeeId;

    @Column(name = "device_id")
    public String deviceId;

    @Column(nullable = false, length = 2)
    public String country;

    @Column(name = "occurred_at", nullable = false)
    public OffsetDateTime occurredAt;

    @Column(name = "received_at", nullable = false)
    public OffsetDateTime receivedAt;

    public static Optional<Transaction> findByRef(String ref) {
        return find("transactionRef", ref).firstResultOptional();
    }

    /** The customer's transactions in [from, to), oldest first. */
    public static List<Transaction> history(String customerId, OffsetDateTime from, OffsetDateTime to) {
        return list("customerId = ?1 and occurredAt >= ?2 and occurredAt < ?3 order by occurredAt",
                customerId, from, to);
    }

    public static boolean paidBefore(String customerId, String payeeId, OffsetDateTime before) {
        return count("customerId = ?1 and payeeId = ?2 and occurredAt < ?3", customerId, payeeId, before) > 0;
    }

    public static boolean usedDeviceBefore(String customerId, String deviceId, OffsetDateTime before) {
        return count("customerId = ?1 and deviceId = ?2 and occurredAt < ?3", customerId, deviceId, before) > 0;
    }
}
