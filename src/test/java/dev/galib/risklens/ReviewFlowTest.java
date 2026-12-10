package dev.galib.risklens;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ReviewFlowTest {

    private static RequestSpecification as(String user) {
        return given().auth().preemptive().basic(user, user + "-secret").contentType(ContentType.JSON);
    }

    @Test
    void heldTransactionCanBeApprovedOnceAndIsAudited() {
        // a brand-new customer's first transfer, to a new payee from a new device: held for review
        Map<String, Object> body = TestData.tx("C-1008", "TRANSFER", "MOBILE", 300, "GBP", "P-NEW-5", "D-NEW-5", "GB",
                "2026-11-05T15:00:00+06:00");
        String ref = (String) body.get("transactionRef");
        as("client").header("Idempotency-Key", TestData.key()).body(body)
                .post("/api/v1/transactions").then().statusCode(201).body("decision", equalTo("REVIEW"));

        List<Map<String, Object>> pending = as("analyst").get("/api/v1/reviews?status=PENDING&limit=200")
                .then().statusCode(200).extract().jsonPath().getList("$");
        Number reviewId = pending.stream()
                .filter(r -> ref.equals(((Map<?, ?>) r.get("assessment")).get("transactionRef")))
                .map(r -> (Number) r.get("reviewId"))
                .findFirst().orElseThrow();

        as("analyst").body(Map.of("verdict", "APPROVE", "note", "Called customer, confirmed"))
                .post("/api/v1/reviews/" + reviewId + "/decision")
                .then().statusCode(200)
                .body("status", equalTo("APPROVED"))
                .body("decidedBy", equalTo("analyst"));

        as("analyst").body(Map.of("verdict", "BLOCK"))
                .post("/api/v1/reviews/" + reviewId + "/decision")
                .then().statusCode(409).body("code", equalTo("ALREADY_DECIDED"));

        as("analyst").get("/api/v1/audit?entityId=" + ref)
                .then().statusCode(200)
                .body("eventType", hasItem("TRANSACTION_ASSESSED"))
                .body("eventType", hasItem("REVIEW_APPROVED"));
    }

    @Test
    void clientsCannotSeeTheReviewQueue() {
        as("client").get("/api/v1/reviews").then().statusCode(403);
    }

    @Test
    void statsAreAvailableToAnalysts() {
        int total = as("analyst").get("/api/v1/stats").then().statusCode(200).extract().path("total");
        Assertions.assertTrue(total >= 0);
    }
}
