package dev.galib.risklens.review;

import dev.galib.risklens.transaction.AssessmentResponse;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

public final class ReviewDtos {

    private ReviewDtos() {
    }

    /** Analyst's verdict on a held transaction. */
    public enum Verdict { APPROVE, BLOCK }

    public record DecisionRequest(@NotNull Verdict verdict, @Size(max = 500) String note) {
    }

    public record ReviewView(Long reviewId, ReviewStatus status, OffsetDateTime openedAt, String decidedBy,
                             OffsetDateTime decidedAt, String note, AssessmentResponse assessment) {
    }
}
