package dev.galib.risklens;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** End-to-end scoring scenarios with real customer history. Each test uses its own customer. */
@QuarkusTest
class ScoringFlowTest {

    private static ValidatableResponse submit(Map<String, Object> body) {
        return given().auth().preemptive().basic("client", "client-secret").contentType(ContentType.JSON)
                .header("Idempotency-Key", TestData.key()).body(body)
                .post("/api/v1/transactions").then().statusCode(201);
    }

    /** Five ordinary card payments to the same shop over five days. */
    private static void history(String customer, Object amount, String currency, String payee, String device,
                                String country) {
        for (int day = 1; day <= 5; day++) {
            submit(TestData.tx(customer, "PAYMENT", "MOBILE", amount, currency, payee, device, country,
                    "2026-11-0" + day + "T12:00:00+06:00"));
        }
    }

    @Test
    void normalPaymentIsApprovedWithoutReasons() {
        history("C-1007", 50, "GBP", "M-COFFEE", "D-1007", "GB");
        submit(TestData.tx("C-1007", "PAYMENT", "MOBILE", 45, "GBP", "M-COFFEE", "D-1007", "GB",
                "2026-11-08T12:00:00+06:00"))
                .body("decision", equalTo("APPROVE"));
    }

    @Test
    void elderlyLargeTransferToNewPayeeIsBlocked() {
        history("C-1003", 20000, "BDT", "M-SUPER", "D-1003", "BD");
        submit(TestData.tx("C-1003", "TRANSFER", "ATM", 200000, "BDT", "P-UNKNOWN-1", "ATM-DHK-9", "BD",
                "2026-11-08T13:30:00+06:00"))
                .body("decision", equalTo("BLOCK"))
                .body("reasons.code", hasItem("ELDERLY_NEW_PAYEE_LARGE_TRANSFER"))
                .body("reasons.code", hasItem("AMOUNT_SPIKE"))
                .body("reasons.source", hasItem("MODEL"));
    }

    @Test
    void burstOfPaymentsTriggersVelocityRule() {
        for (int i = 0; i < 5; i++) {
            submit(TestData.tx("C-1005", "PAYMENT", "WEB", 900, "BDT", "M-GAMES", "D-1005", "BD",
                    "2026-11-03T12:0" + i + ":00+06:00"));
        }
        submit(TestData.tx("C-1005", "PAYMENT", "WEB", 900, "BDT", "M-GAMES", "D-1005", "BD",
                "2026-11-03T12:06:00+06:00"))
                .body("reasons.code", hasItem("HIGH_VELOCITY"))
                .body("decision", not(equalTo("APPROVE")));
    }
}
