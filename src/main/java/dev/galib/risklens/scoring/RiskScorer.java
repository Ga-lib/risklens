package dev.galib.risklens.scoring;

/** Scores a transaction. Implementations must be fast and side-effect free. */
public interface RiskScorer {
    RiskResult score(TransactionContext ctx);
}
