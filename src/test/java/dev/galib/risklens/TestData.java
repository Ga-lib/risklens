package dev.galib.risklens;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Builds transaction request bodies for tests. */
public final class TestData {

    private TestData() {
    }

    public static Map<String, Object> tx(String customer, String type, String channel, Object amount, String currency,
                                         String payee, String device, String country, String occurredAt) {
        Map<String, Object> body = new HashMap<>();
        body.put("transactionRef", "T-" + UUID.randomUUID());
        body.put("customerId", customer);
        body.put("amount", amount);
        body.put("currency", currency);
        body.put("channel", channel);
        body.put("type", type);
        body.put("payeeId", payee);
        body.put("deviceId", device);
        body.put("country", country);
        body.put("occurredAt", occurredAt);
        return body;
    }

    public static String key() {
        return "key-" + UUID.randomUUID();
    }
}
