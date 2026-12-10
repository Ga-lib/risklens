package dev.galib.risklens.features;

/**
 * Model inputs for one transaction. The order of {@link #values()} is a contract with
 * ml/train_model.py (FEATURES) and the exported model JSON.
 */
public record FeatureVector(double amountRatio, int txLastHour, boolean newPayee, boolean night, boolean foreign,
                            boolean newDevice, boolean elderly, boolean atm, boolean transfer, int age,
                            boolean hasHistory) {

    public static final String[] NAMES = {"log_amount_ratio", "tx_last_hour", "new_payee", "night", "foreign",
        "new_device", "elderly", "channel_atm", "transfer"};

    public double[] values() {
        return new double[] {Math.log(Math.max(amountRatio, 1e-6)), txLastHour, b(newPayee), b(night), b(foreign),
            b(newDevice), b(elderly), b(atm), b(transfer)};
    }

    private static double b(boolean v) {
        return v ? 1.0 : 0.0;
    }
}
