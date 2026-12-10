package dev.galib.risklens.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.galib.risklens.customer.Customer;
import dev.galib.risklens.features.FeatureVector;
import dev.galib.risklens.transaction.Channel;
import dev.galib.risklens.transaction.TransactionRequest;
import dev.galib.risklens.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

/** Plain unit tests: no database, no HTTP. */
class HybridRiskScorerTest {
    private final RiskModel model = new RiskModel("model/risk-model-v1.json", new ObjectMapper());
    private final HybridRiskScorer scorer = new HybridRiskScorer(model, 70, 90);

    private static TransactionContext ctx(TransactionType type, FeatureVector f) {
        TransactionRequest tx = new TransactionRequest("T-1", "C-1", BigDecimal.TEN, "JPY", Channel.WEB, type, "P",
                "D", "JP", OffsetDateTime.parse("2026-11-01T12:00:00+09:00"));
        Customer c = new Customer();
        c.id = "C-1";
        c.birthYear = 1990;
        c.homeCountry = "JP";
        return new TransactionContext(tx, c, f);
    }

    private static FeatureVector normal() {
        return new FeatureVector(1.0, 0, false, false, false, false, false, false, false, 36, true);
    }

    @Test
    void ordinaryBehaviourIsApproved() {
        RiskResult r = scorer.score(ctx(TransactionType.PAYMENT, normal()));
        assertEquals(Decision.APPROVE, r.decision());
        assertTrue(r.score() < 20, "score was " + r.score());
    }

    @Test
    void elderlyScamPatternIsBlockedWithReadableReasons() {
        FeatureVector f = new FeatureVector(10.0, 0, true, false, false, true, true, true, true, 78, true);
        RiskResult r = scorer.score(ctx(TransactionType.TRANSFER, f));
        assertEquals(Decision.BLOCK, r.decision());
        assertTrue(r.reasons().stream().anyMatch(x -> x.code().equals("ELDERLY_NEW_PAYEE_LARGE_TRANSFER")));
        assertTrue(r.reasons().stream().anyMatch(x -> x.source().equals("MODEL") && x.message().contains("10.0x")));
    }

    @Test
    void moreRiskSignalsNeverLowerTheScore() {
        int base = scorer.score(ctx(TransactionType.PAYMENT, normal())).score();
        FeatureVector risky = new FeatureVector(1.0, 0, true, false, false, true, false, false, false, 36, true);
        assertTrue(scorer.score(ctx(TransactionType.PAYMENT, risky)).score() > base);
    }

    @Test
    void thresholdsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new HybridRiskScorer(model, 90, 70));
    }

    @Test
    void scoringIsFast() {
        FeatureVector f = new FeatureVector(4.0, 2, true, true, false, true, false, true, true, 40, true);
        long start = System.nanoTime();
        for (int i = 0; i < 10_000; i++) {
            scorer.score(ctx(TransactionType.TRANSFER, f));
        }
        double perCallMs = (System.nanoTime() - start) / 1e6 / 10_000;
        assertTrue(perCallMs < 1.0, "average " + perCallMs + " ms per score");
    }
}
