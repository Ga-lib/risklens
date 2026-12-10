package dev.galib.risklens.stats;

import dev.galib.risklens.review.ReviewCase;
import dev.galib.risklens.review.ReviewStatus;
import dev.galib.risklens.scoring.Assessment;
import dev.galib.risklens.scoring.Decision;
import dev.galib.risklens.transaction.AssessmentResponse;
import dev.galib.risklens.transaction.Transaction;
import dev.galib.risklens.transaction.TransactionService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/stats")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("analyst")
@Tag(name = "Stats", description = "Numbers for the operations dashboard")
public class StatsResource {
    private final TransactionService transactions;

    public StatsResource(TransactionService transactions) {
        this.transactions = transactions;
    }

    public record Stats(long total, Map<Decision, Long> byDecision, long pendingReviews, double avgLatencyMs,
                        List<AssessmentResponse> latest) {
    }

    @GET
    @Transactional
    @Operation(summary = "Decisions in the last 24 hours, pending reviews and the latest assessments")
    public Stats get() {
        OffsetDateTime since = OffsetDateTime.now(ZoneOffset.UTC).minusHours(24);
        Map<Decision, Long> byDecision = new EnumMap<>(Decision.class);
        long total = 0;
        for (Decision d : Decision.values()) {
            long n = Assessment.count("decision = ?1 and createdAt >= ?2", d, since);
            byDecision.put(d, n);
            total += n;
        }
        List<Assessment> recent = Assessment.<Assessment>find("createdAt >= ?1 order by createdAt desc", since)
                .page(0, 25).list();
        double avgLatency = recent.stream().mapToInt(a -> a.latencyMs).average().orElse(0);
        List<AssessmentResponse> latest = recent.stream()
                .map(a -> transactions.toResponse(a, Transaction.findById(a.transactionId)))
                .toList();
        return new Stats(total, byDecision, ReviewCase.count("status", ReviewStatus.PENDING), avgLatency, latest);
    }
}
