package dev.galib.risklens.transaction;

public enum TransactionType {
    WITHDRAWAL, TRANSFER, PAYMENT;

    /** Transfers and payments go to someone; withdrawals do not. */
    public boolean needsPayee() {
        return this != WITHDRAWAL;
    }
}
