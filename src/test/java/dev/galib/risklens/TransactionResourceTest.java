package dev.galib.risklens;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;

import dev.galib.risklens.transaction.Transaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.transaction.Transactional;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TransactionResourceTest {

    private static RequestSpecification client() {
        return given().auth().preemptive().basic("client", "client-secret").contentType(ContentType.JSON);
    }

    private static Map<String, Object> transfer(String customer) {
        return TestData.tx(customer, "TRANSFER", "MOBILE", 25000, "JPY", "P-777", "D-test", "JP",
                "2026-11-02T12:00:00+09:00");
    }

    @Transactional
    long countByRef(String ref) {
        return Transaction.count("transactionRef", ref);
    }

    @Test
    void scoresATransactionAndReturnsReasons() {
        client().header("Idempotency-Key", TestData.key()).body(transfer("C-1001"))
                .when().post("/api/v1/transactions")
                .then().statusCode(201)
                .body("assessmentId", notNullValue())
                .body("decision", notNullValue())
                .body("score", notNullValue())
                .body("modelVersion", equalTo("lr-v1"))
                .body("reasons", notNullValue());
    }

    @Test
    void retryWithSameKeyAndBodyReturnsStoredResult() {
        String key = TestData.key();
        Map<String, Object> body = transfer("C-1002");
        String id = client().header("Idempotency-Key", key).body(body)
                .post("/api/v1/transactions").then().statusCode(201).extract().path("assessmentId");
        client().header("Idempotency-Key", key).body(body)
                .post("/api/v1/transactions")
                .then().statusCode(200)
                .header("Idempotent-Replay", "true")
                .body("assessmentId", equalTo(id));
        Assertions.assertEquals(1, countByRef((String) body.get("transactionRef")));
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        String key = TestData.key();
        Map<String, Object> body = transfer("C-1002");
        client().header("Idempotency-Key", key).body(body).post("/api/v1/transactions").then().statusCode(201);
        body.put("amount", 99999);
        client().header("Idempotency-Key", key).body(body)
                .post("/api/v1/transactions")
                .then().statusCode(409).body("code", equalTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void sameTransactionUnderNewKeyIsADuplicate() {
        Map<String, Object> body = transfer("C-1002");
        client().header("Idempotency-Key", TestData.key()).body(body).post("/api/v1/transactions").then().statusCode(201);
        client().header("Idempotency-Key", TestData.key()).body(body)
                .post("/api/v1/transactions")
                .then().statusCode(409).body("code", equalTo("DUPLICATE_TRANSACTION"));
    }

    @Test
    void missingIdempotencyKeyIsRejected() {
        client().body(transfer("C-1001"))
                .post("/api/v1/transactions")
                .then().statusCode(400).body("code", equalTo("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void invalidFieldsAreListed() {
        Map<String, Object> body = transfer("C-1001");
        body.put("amount", -5);
        body.put("payeeId", null);
        body.put("currency", "yen");
        client().header("Idempotency-Key", TestData.key()).body(body)
                .post("/api/v1/transactions")
                .then().statusCode(400)
                .contentType("application/problem+json")
                .body("code", equalTo("VALIDATION_FAILED"))
                .body("errors", hasKey("amount"))
                .body("errors", hasKey("payeeId"))
                .body("errors", hasKey("currency"));
    }

    @Test
    void unknownCustomerIsRejected() {
        client().header("Idempotency-Key", TestData.key()).body(transfer("C-9999"))
                .post("/api/v1/transactions")
                .then().statusCode(400).body("errors.customerId", equalTo("unknown customer"));
    }

    @Test
    void malformedJsonIsAClearError() {
        client().header("Idempotency-Key", TestData.key()).body("{ not json")
                .post("/api/v1/transactions")
                .then().statusCode(400)
                .contentType("application/problem+json")
                .body("code", equalTo("MALFORMED_JSON"));
    }

    @Test
    void unknownTransactionIs404() {
        client().get("/api/v1/transactions/NOPE-123/assessment")
                .then().statusCode(404).body("code", equalTo("NOT_FOUND"));
    }

    @Test
    void scoringNeedsTheClientRole() {
        given().contentType(ContentType.JSON).body(transfer("C-1001"))
                .post("/api/v1/transactions").then().statusCode(401);
        given().auth().preemptive().basic("analyst", "analyst-secret").contentType(ContentType.JSON)
                .header("Idempotency-Key", TestData.key()).body(transfer("C-1001"))
                .post("/api/v1/transactions").then().statusCode(403);
    }
}
