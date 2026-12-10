package dev.galib.risklens.review;

import dev.galib.risklens.audit.AuditService;
import dev.galib.risklens.common.ApiException;
import dev.galib.risklens.review.ReviewDtos.DecisionRequest;
import dev.galib.risklens.review.ReviewDtos.ReviewView;
import dev.galib.risklens.review.ReviewDtos.Verdict;
import dev.galib.risklens.scoring.Assessment;
import dev.galib.risklens.transaction.Transaction;
import dev.galib.risklens.transaction.TransactionService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ReviewService {
    private final TransactionService transactions;
    private final AuditService audit;

    public ReviewService(TransactionService transactions, AuditService audit) {
        this.transactions = transactions;
        this.audit = audit;
    }

    /** Oldest first, so nothing waits forever. */
    @Transactional
    public List<ReviewView> list(ReviewStatus status, int limit) {
        return ReviewCase.<ReviewCase>find("status = ?1 order by createdAt", status)
                .page(0, Math.min(Math.max(limit, 1), 200)).list().stream()
                .map(this::view).toList();
    }

    @Transactional
    public ReviewView decide(Long reviewId, DecisionRequest request, String analyst) {
        if (request == null || request.verdict() == null) {
            throw new ApiException(400, "VALIDATION_FAILED", "Some fields are invalid.", Map.of("verdict", "must not be null"));
        }
        ReviewCase c = ReviewCase.findById(reviewId);
        if (c == null) {
            throw ApiException.notFound("Review " + reviewId + " was not found.");
        }
        if (c.status != ReviewStatus.PENDING) {
            throw ApiException.conflict("ALREADY_DECIDED",
                    "This review was already " + c.status.name().toLowerCase() + " by " + c.decidedBy + ".");
        }
        c.status = request.verdict() == Verdict.APPROVE ? ReviewStatus.APPROVED : ReviewStatus.BLOCKED;
        c.decidedBy = analyst;
        c.decidedAt = OffsetDateTime.now(ZoneOffset.UTC);
        c.note = request.note();
        Assessment a = Assessment.findById(c.assessmentId);
        Transaction tx = Transaction.findById(a.transactionId);
        audit.record("REVIEW_" + c.status.name(), tx.transactionRef, analyst,
                request.note() == null ? "" : request.note());
        return view(c);
    }

    private ReviewView view(ReviewCase c) {
        Assessment a = Assessment.findById(c.assessmentId);
        Transaction tx = Transaction.findById(a.transactionId);
        return new ReviewView(c.id, c.status, c.createdAt, c.decidedBy, c.decidedAt, c.note,
                transactions.toResponse(a, tx));
    }
}
