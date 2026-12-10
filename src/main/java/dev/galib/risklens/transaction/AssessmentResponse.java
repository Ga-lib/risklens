package dev.galib.risklens.transaction;

import dev.galib.risklens.scoring.Decision;
import dev.galib.risklens.scoring.Reason;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** What the client receives after submitting a transaction. */
public record AssessmentResponse(UUID assessmentId, String transactionRef, String customerId, BigDecimal amount,
                                 String currency, Decision decision, int score, int modelScore, List<Reason> reasons,
                                 String modelVersion, int latencyMs, OffsetDateTime assessedAt) {
}
