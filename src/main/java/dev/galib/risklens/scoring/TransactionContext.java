package dev.galib.risklens.scoring;

import dev.galib.risklens.customer.Customer;
import dev.galib.risklens.features.FeatureVector;
import dev.galib.risklens.transaction.TransactionRequest;

/** Everything a scorer needs: the transaction, who made it, and the derived features. */
public record TransactionContext(TransactionRequest transaction, Customer customer, FeatureVector features) {
}
