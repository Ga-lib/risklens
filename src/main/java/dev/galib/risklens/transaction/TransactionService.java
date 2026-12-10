package dev.galib.risklens.transaction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.galib.risklens.audit.AuditService;
import dev.galib.risklens.common.ApiException;
import dev.galib.risklens.customer.Customer;
import dev.galib.risklens.features.FeatureExtractor;
import dev.galib.risklens.review.ReviewCase;
import dev.galib.risklens.scoring.Assessment;
import dev.galib.risklens.scoring.Decision;
import dev.galib.risklens.scoring.Reason;
import dev.galib.risklens.scoring.RiskResult;
import dev.galib.risklens.scoring.RiskScorer;
import dev.galib.risklens.scoring.TransactionContext;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Accepts a transaction, scores it and stores the result in one database transaction.
 * Idempotent: the same Idempotency-Key with the same request returns the stored result.
 */
@ApplicationScoped
public class TransactionService {

    /** Result plus whether it was a replay of an earlier request. */
    public record Outcome(AssessmentResponse response, boolean replay) {
    }

    private final Validator validator;
    private final FeatureExtractor features;
    private final RiskScorer scorer;
    private final AuditService audit;
    private final ObjectMapper json;
    private final MeterRegistry metrics;

    public TransactionService(Validator validator, FeatureExtractor features, RiskScorer scorer, AuditService audit,
                              ObjectMapper json, MeterRegistry metrics) {
        this.validator = validator;
        this.features = features;
        this.scorer = scorer;
        this.audit = audit;
        this.json = json;
        this.metrics = metrics;
    }

    @Transactional
    public Outcome submit(String idempotencyKey, TransactionRequest req, String actor) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(400, "IDEMPOTENCY_KEY_REQUIRED", "Send a unique Idempotency-Key header with every transaction.");
        }
        if (idempotencyKey.length() > 100) {
            throw new ApiException(400, "IDEMPOTENCY_KEY_INVALID", "Idempotency-Key must be at most 100 characters.");
        }
        validate(req);

        String hash = sha256(req.canonical());
        IdempotencyRecord previous = IdempotencyRecord.findById(idempotencyKey);
        if (previous != null) {
            if (!previous.requestHash.equals(hash)) {
                throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED",
                        "This Idempotency-Key was already used for a different transaction.");
            }
            Assessment stored = Assessment.findById(previous.assessmentId);
            return new Outcome(toResponse(stored, Transaction.findById(stored.transactionId)), true);
        }
        if (Transaction.findByRef(req.transactionRef()).isPresent()) {
            throw ApiException.conflict("DUPLICATE_TRANSACTION",
                    "Transaction " + req.transactionRef() + " was already submitted with another Idempotency-Key.");
        }
        Customer customer = Customer.findById(req.customerId());
        if (customer == null) {
            throw new ApiException(400, "VALIDATION_FAILED", "Some fields are invalid.",
                    Map.of("customerId", "unknown customer"));
        }

        long start = System.nanoTime();
        RiskResult result = scorer.score(new TransactionContext(req, customer, features.extract(req, customer)));
        int latencyMs = (int) ((System.nanoTime() - start) / 1_000_000);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Transaction tx = new Transaction();
        tx.transactionRef = req.transactionRef();
        tx.customerId = req.customerId();
        tx.amount = req.amount();
        tx.currency = req.currency();
        tx.channel = req.channel();
        tx.type = req.type();
        tx.payeeId = req.payeeId();
        tx.deviceId = req.deviceId();
        tx.country = req.country();
        tx.occurredAt = req.occurredAt();
        tx.receivedAt = now;
        tx.persist();

        Assessment a = new Assessment();
        a.id = UUID.randomUUID();
        a.transactionId = tx.id;
        a.decision = result.decision();
        a.score = result.score();
        a.modelScore = result.modelScore();
        a.reasons = writeReasons(result.reasons());
        a.modelVersion = result.modelVersion();
        a.latencyMs = latencyMs;
        a.createdAt = now;
        a.persist();

        IdempotencyRecord record = new IdempotencyRecord();
        record.key = idempotencyKey;
        record.requestHash = hash;
        record.assessmentId = a.id;
        record.createdAt = now;
        record.persist();

        if (result.decision() == Decision.REVIEW) {
            ReviewCase.open(a.id, now);
        }
        audit.record("TRANSACTION_ASSESSED", tx.transactionRef, actor,
                result.decision() + " score=" + result.score() + " model=" + result.modelVersion());
        metrics.counter("risklens.decisions", "decision", result.decision().name()).increment();
        return new Outcome(toResponse(a, tx), false);
    }

    public AssessmentResponse findByRef(String transactionRef) {
        Transaction tx = Transaction.findByRef(transactionRef)
                .orElseThrow(() -> ApiException.notFound("Transaction " + transactionRef + " was not found."));
        return toResponse(Assessment.forTransaction(tx.id), tx);
    }

    public AssessmentResponse toResponse(Assessment a, Transaction tx) {
        return new AssessmentResponse(a.id, tx.transactionRef, tx.customerId, tx.amount, tx.currency, a.decision,
                a.score, a.modelScore, readReasons(a.reasons), a.modelVersion, a.latencyMs, a.createdAt);
    }

    private void validate(TransactionRequest req) {
        if (req == null) {
            throw new ApiException(400, "VALIDATION_FAILED", "Request body is required.");
        }
        Map<String, String> errors = new TreeMap<>();
        for (ConstraintViolation<TransactionRequest> v : validator.validate(req)) {
            errors.putIfAbsent(v.getPropertyPath().toString(), v.getMessage());
        }
        if (req.type() != null && req.type().needsPayee() && (req.payeeId() == null || req.payeeId().isBlank())) {
            errors.putIfAbsent("payeeId", "is required for " + req.type());
        }
        if (!errors.isEmpty()) {
            throw new ApiException(400, "VALIDATION_FAILED", "Some fields are invalid.", errors);
        }
    }

    private String writeReasons(List<Reason> reasons) {
        try {
            return json.writeValueAsString(reasons);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private List<Reason> readReasons(String text) {
        try {
            return json.readValue(text, new TypeReference<List<Reason>>() { });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
