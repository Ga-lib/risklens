package dev.galib.risklens.features;

import dev.galib.risklens.customer.Customer;
import dev.galib.risklens.transaction.Channel;
import dev.galib.risklens.transaction.Transaction;
import dev.galib.risklens.transaction.TransactionRequest;
import dev.galib.risklens.transaction.TransactionType;
import jakarta.enterprise.context.ApplicationScoped;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Builds the feature vector from the incoming transaction and the customer's history (before this transaction). */
@ApplicationScoped
public class FeatureExtractor {
    static final int ELDERLY_AGE = 70;

    private final ZoneId zone;
    private final int historyDays;

    public FeatureExtractor(@ConfigProperty(name = "risklens.timezone") String timezone,
                            @ConfigProperty(name = "risklens.history-days") int historyDays) {
        this.zone = ZoneId.of(timezone);
        this.historyDays = historyDays;
    }

    public FeatureVector extract(TransactionRequest tx, Customer customer) {
        List<Transaction> history = Transaction.history(customer.id,
                tx.occurredAt().minusDays(historyDays), tx.occurredAt());

        BigDecimal avg = history.stream().map(t -> t.amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        double ratio = history.isEmpty() ? 1.0
                : tx.amount().doubleValue() / (avg.doubleValue() / history.size());

        int lastHour = (int) history.stream()
                .filter(t -> Duration.between(t.occurredAt, tx.occurredAt()).toMinutes() < 60)
                .count();
        boolean newPayee = tx.payeeId() != null
                && !Transaction.paidBefore(customer.id, tx.payeeId(), tx.occurredAt());
        boolean newDevice = tx.deviceId() != null
                && !Transaction.usedDeviceBefore(customer.id, tx.deviceId(), tx.occurredAt());
        int localHour = tx.occurredAt().atZoneSameInstant(zone).getHour();
        int age = customer.ageIn(tx.occurredAt().atZoneSameInstant(zone).getYear());

        return new FeatureVector(ratio, lastHour, newPayee, localHour < 5, !tx.country().equals(customer.homeCountry),
                newDevice, age >= ELDERLY_AGE, tx.channel() == Channel.ATM, tx.type() == TransactionType.TRANSFER,
                age, !history.isEmpty());
    }
}
