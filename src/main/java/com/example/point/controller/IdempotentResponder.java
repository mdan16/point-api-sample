package com.example.point.controller;

import com.example.point.service.IdempotencyService;
import com.example.point.service.IdempotentRequest;
import com.example.point.service.StoredResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 更新系 API の共通処理。HTTP のリクエストとレスポンスを、冪等性の仕組みに橋渡しする（設計資料 6.1）。
 */
@Component
class IdempotentResponder {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    /** サンプルのため自己申告のヘッダーにしている。本番では認証結果からクライアントを特定すること。 */
    static final String CLIENT_ID = "X-Client-Id";

    private final IdempotencyService idempotencyService;
    private final JsonMapper jsonMapper;

    IdempotentResponder(IdempotencyService idempotencyService, JsonMapper jsonMapper) {
        this.idempotencyService = idempotencyService;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @param body 検証済みのリクエスト本文。本文のない API では null
     * @param action 実行する処理。戻り値がレスポンスの本文になる
     */
    ResponseEntity<String> respond(HttpServletRequest http, Object body, HttpStatus status, Supplier<?> action) {
        IdempotentRequest request =
                new IdempotentRequest(requireHeader(http, CLIENT_ID), requireHeader(http, IDEMPOTENCY_KEY), hash(http, body));
        StoredResponse response = idempotencyService.execute(
                request, () -> new StoredResponse(status.value(), jsonMapper.writeValueAsString(action.get())));
        return ResponseEntity.status(response.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(response.body());
    }

    private static String requireHeader(HttpServletRequest http, String name) {
        String value = http.getHeader(name);
        if (value == null || value.isBlank()) {
            ErrorResponseException error = new ErrorResponseException(HttpStatus.BAD_REQUEST);
            error.setDetail(name + " ヘッダーは必須です");
            throw error;
        }
        return value;
    }

    /** 本文は読み取った値から作り直して要約する。空白や項目順の違いだけなら同じ内容とみなす。 */
    private String hash(HttpServletRequest http, Object body) {
        String content = http.getMethod() + " " + http.getRequestURI() + "\n" + jsonMapper.writeValueAsString(body);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
