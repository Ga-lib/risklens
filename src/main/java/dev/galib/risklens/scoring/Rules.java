package dev.galib.risklens.scoring;

import dev.galib.risklens.features.FeatureVector;
import dev.galib.risklens.transaction.TransactionType;
import java.util.List;
import java.util.Optional;

/**
 * Hand-written rules that encode known fraud patterns. They catch cases the model may
 * under-weight and are easy for compliance teams to audit. Weights combine with the model
 * probability as independent risk signals: risk = 1 - (1 - p) x product(1 - weight).
 */
public final class Rules {

    private Rules() {
    }

    public static List<Rule> defaults() {
        return List.of(Rules::velocity, Rules::elderlyLargeTransferToNewPayee, Rules::amountSpike,
                Rules::newDeviceAbroad, Rules::nightLargeTransfer);
    }

    private static Optional<Reason> rule(String code, String message, double weight) {
        return Optional.of(new Reason(code, message, weight, "RULE"));
    }

    /** Card testing and scripted attacks: many attempts in a short window. */
    static Optional<Reason> velocity(TransactionContext ctx) {
        int n = ctx.features().txLastHour();
        return n >= 5 ? rule("HIGH_VELOCITY", n + " transactions in the last hour (limit 5)", 0.45) : Optional.empty();
    }

    /** Phone scams typically push older customers to send large sums to accounts they never used. */
    static Optional<Reason> elderlyLargeTransferToNewPayee(TransactionContext ctx) {
        FeatureVector f = ctx.features();
        boolean fires = f.elderly() && f.newPayee() && ctx.transaction().type() == TransactionType.TRANSFER
                && f.amountRatio() >= 3;
        return fires ? rule("ELDERLY_NEW_PAYEE_LARGE_TRANSFER",
                "Large transfer to a new payee by a customer aged " + f.age() + ": confirm by phone before release", 0.6)
                : Optional.empty();
    }

    /** Amounts far above the customer's normal level. */
    static Optional<Reason> amountSpike(TransactionContext ctx) {
        FeatureVector f = ctx.features();
        return f.hasHistory() && f.amountRatio() >= 8
                ? rule("AMOUNT_SPIKE", String.format("Amount is %.0fx the 30-day average", f.amountRatio()), 0.35)
                : Optional.empty();
    }

    /** Typical account takeover: unknown device in another country. */
    static Optional<Reason> newDeviceAbroad(TransactionContext ctx) {
        FeatureVector f = ctx.features();
        return f.newDevice() && f.foreign()
                ? rule("NEW_DEVICE_ABROAD", "Unknown device used outside the customer's home country", 0.4)
                : Optional.empty();
    }

    static Optional<Reason> nightLargeTransfer(TransactionContext ctx) {
        FeatureVector f = ctx.features();
        return f.night() && f.transfer() && f.amountRatio() >= 3
                ? rule("NIGHT_LARGE_TRANSFER", "Large transfer between midnight and 5 am", 0.25)
                : Optional.empty();
    }
}
