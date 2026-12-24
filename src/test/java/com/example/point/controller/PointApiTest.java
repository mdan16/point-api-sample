package com.example.point.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.point.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@DisplayName("11章 API")
@AutoConfigureMockMvc
class PointApiTest extends IntegrationTest {

    private static final String GRANTS = "/v1/users/user-1/grants";
    private static final String RESERVATIONS = "/v1/users/user-1/reservations";
    private static final String GRANT_200 = """
            {"amount": 200, "lastValidDate": "2027-03-31", "sourceType": "ORDER", "sourceId": "order-1"}""";

    @Autowired MockMvcTester mvc;

    private int keySequence;

    @Test
    void 付与から返還までの一連の流れ() {
        assertThat(post(GRANTS, GRANT_200)).hasStatus(201).bodyJson()
                .isLenientlyEqualTo("""
                        {"userId": "user-1", "amount": 200, "expiresAt": "2027-03-31T15:00:00Z"}""");

        MvcTestResult reserved = post(RESERVATIONS, "{\"amount\": 150}");
        assertThat(reserved).hasStatus(201).bodyJson()
                .isLenientlyEqualTo("{\"amount\": 150, \"status\": \"ACTIVE\", \"expiresAt\": \"2027-01-15T00:30:00Z\"}");

        MvcTestResult captured = post(
                "/v1/reservations/" + read(reserved, "$.reservationId") + "/capture", "{\"amount\": 120}");
        assertThat(captured).hasStatus(200).bodyJson()
                .isLenientlyEqualTo("{\"captured\": 120, \"released\": 30}");

        assertThat(post("/v1/transactions/" + read(captured, "$.transactionId") + "/refunds", "{\"amount\": 20}"))
                .hasStatus(201).bodyJson().isLenientlyEqualTo("{\"amount\": 20}");

        assertThat(mvc.get().uri("/v1/users/user-1/balance")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"available": 100, "reserved": 0,
                 "expiring": [{"amount": 100, "expiresAt": "2027-03-31T15:00:00Z"}]}""");
        assertThat(mvc.get().uri("/v1/users/user-1/transactions?limit=2")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("""
                        {"transactions": [{"type": "REFUND", "amount": 20}, {"type": "RELEASE", "amount": 30}],
                         "nextCursor": 4}""");
    }

    @Test
    void 確定の本文を省略すると全額を確定する() {
        post(GRANTS, GRANT_200);
        Object id = read(post(RESERVATIONS, "{\"amount\": 150}"), "$.reservationId");

        assertThat(post("/v1/reservations/" + id + "/capture", null)).hasStatus(200).bodyJson()
                .isLenientlyEqualTo("{\"captured\": 150, \"released\": 0}");
    }

    @Test
    void 解放と付与取消() {
        Object grantId = read(post(GRANTS, GRANT_200), "$.grantId");
        Object reservationId = read(post(RESERVATIONS, "{\"amount\": 150}"), "$.reservationId");

        assertThat(post("/v1/reservations/" + reservationId + "/release", null))
                .hasStatus(200).bodyJson().isLenientlyEqualTo("{\"status\": \"RELEASED\"}");
        assertThat(post("/v1/grants/" + grantId + "/cancel", null))
                .hasStatus(200).bodyJson().isLenientlyEqualTo("{\"cancelled\": 200, \"shortfall\": 0}");
    }

    @Nested
    @DisplayName("6.1 Idempotency-Key")
    class Idempotency {

        @Test
        void 同じキーの再送には_同じレスポンスを返し_処理は1回だけ() {
            post(GRANTS, GRANT_200);
            MvcTestResult first = post(RESERVATIONS, "{\"amount\": 50}", "retry-key");
            MvcTestResult second = post(RESERVATIONS, "{ \"amount\":50 }", "retry-key");

            assertThat(second).hasStatus(201);
            assertThat(read(second, "$.reservationId")).isEqualTo(read(first, "$.reservationId"));
            assertBalance(150, 50);
        }

        @Test
        void 同じキーで本文かURLが違えば409() {
            post(GRANTS, GRANT_200);
            post(RESERVATIONS, "{\"amount\": 50}", "key");

            assertError(post(RESERVATIONS, "{\"amount\": 51}", "key"), 409, "IDEMPOTENCY_KEY_REUSED");
            assertError(post("/v1/users/user-2/reservations", "{\"amount\": 50}", "key"), 409, "IDEMPOTENCY_KEY_REUSED");
        }

        @ParameterizedTest
        @ValueSource(strings = {"Idempotency-Key", "X-Client-Id"})
        void 更新系では必須のヘッダーがなければ400(String missing) {
            var request = mvc.post().uri(GRANTS).contentType(MediaType.APPLICATION_JSON).content(GRANT_200);
            if (!missing.equals("Idempotency-Key")) request.header("Idempotency-Key", "k");
            if (!missing.equals("X-Client-Id")) request.header("X-Client-Id", "c");

            assertThat(request.exchange()).hasStatus(400);
            assertThat(countRows("transactions")).isZero();
        }
    }

    @Nested
    @DisplayName("主なエラー")
    class Errors {

        @Test
        void 残高不足は422() {
            assertError(post(RESERVATIONS, "{\"amount\": 1}"), 422, "INSUFFICIENT_BALANCE");
        }

        @Test
        void 同じ付与元で内容が違えば409() {
            post(GRANTS, GRANT_200);
            assertError(post(GRANTS, GRANT_200.replace("200", "300")), 409, "GRANT_SOURCE_CONFLICT");
        }

        @Test
        void 対象がなければ404() {
            assertError(post("/v1/grants/1/cancel", null), 404, "GRANT_NOT_FOUND");
            assertError(post("/v1/transactions/1/refunds", "{\"amount\": 1}"), 404, "CAPTURE_NOT_FOUND");
            assertError(post("/v1/reservations/00000000-0000-0000-0000-000000000000/release", null),
                    404, "RESERVATION_NOT_FOUND");
        }

        @Test
        void 解放済みの確定と_返還可能額の超過は409() {
            post(GRANTS, GRANT_200);
            Object released = read(post(RESERVATIONS, "{\"amount\": 10}"), "$.reservationId");
            post("/v1/reservations/" + released + "/release", null);
            assertError(post("/v1/reservations/" + released + "/capture", null), 409, "RESERVATION_NOT_ACTIVE");

            Object captured = read(post(RESERVATIONS, "{\"amount\": 10}"), "$.reservationId");
            Object transactionId = read(post("/v1/reservations/" + captured + "/capture", null), "$.transactionId");
            assertError(post("/v1/transactions/" + transactionId + "/refunds", "{\"amount\": 11}"),
                    409, "REFUND_EXCEEDS_CAPTURE");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"{\"amount\": 0}", "{\"amount\": -1}", "{\"amount\": 1.5}", "{}", "{"})
        @DisplayName("金額は正の整数だけを受け付ける")
        void 不正な金額は400(String body) {
            assertThat(post(RESERVATIONS, body)).hasStatus(400);
        }

        @Test
        void すでに過ぎた有効期限は400() {
            assertError(post(GRANTS, GRANT_200.replace("2027-03-31", "2027-01-14")), 400, "INVALID_EXPIRY");
        }
    }

    private MvcTestResult post(String uri, String body) {
        return post(uri, body, "auto-" + keySequence++);
    }

    private MvcTestResult post(String uri, String body, String key) {
        var request = mvc.post().uri(uri).header("X-Client-Id", "order-service").header("Idempotency-Key", key);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return request.exchange();
    }

    private static Object read(MvcTestResult result, String path) {
        try {
            return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertError(MvcTestResult result, int status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
