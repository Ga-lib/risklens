package dev.galib.risklens.scoring;

import java.util.Optional;

/** A business rule. Returns a reason (with its weight) when it fires. */
public interface Rule {
    Optional<Reason> evaluate(TransactionContext ctx);
}
