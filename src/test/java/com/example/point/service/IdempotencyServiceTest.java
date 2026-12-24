package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.PointException;
import com.example.point.support.IntegrationTest;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("6.1 同じリクエストの再送")
class IdempotencyServiceTest extends IntegrationTest {

    private static final StoredResponse RESPONSE = new StoredResponse(201, "{\"n\": 1}");

    @Autowired IdempotencyService idempotencyService;

    private final Supplier<StoredResponse> grantAction = () -> {
        grant(100, JAN_31);
        return RESPONSE;
    };

    @Test
    void 再送には処理せずに保存済みのレスポンスを返す() {
        assertThat(idempotencyService.execute(request("client-a", "hash"), grantAction)).isEqualTo(RESPONSE);
        assertThat(idempotencyService.execute(request("client-a", "hash"), grantAction)).isEqualTo(RESPONSE);

        assertBalance(100, 0);
    }

    @Test
    void 同じキーで内容が違えば拒否する() {
        idempotencyService.execute(request("client-a", "hash"), grantAction);

        assertThatThrownBy(() -> idempotencyService.execute(request("client-a", "other"), grantAction))
                .extracting("code").isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void キーはクライアントごとに独立している() {
        idempotencyService.execute(request("client-a", "hash"), grantAction);
        idempotencyService.execute(request("client-b", "hash"), grantAction);

        assertBalance(200, 0);
    }

    @Test
    void 失敗したらキーも記帳も残らず_再送時は改めて処理する() {
        assertThatThrownBy(() -> idempotencyService.execute(request("client-a", "hash"), () -> {
            grant(100, JAN_31);
            throw new PointException(ErrorCode.INSUFFICIENT_BALANCE, "失敗");
        })).isInstanceOf(PointException.class);
        assertBalance(0, 0);
        assertThat(countRows("idempotency_keys")).isZero();

        idempotencyService.execute(request("client-a", "hash"), grantAction);
        assertBalance(100, 0);
    }

    @Test
    void 保存期間を過ぎたキーだけを削除する() {
        idempotencyService.execute(request("client-a", "hash"), grantAction);

        clock.advance(Duration.ofHours(72));
        assertThat(idempotencyService.purgeExpiredKeys()).isZero();
        clock.advance(Duration.ofSeconds(1));
        assertThat(idempotencyService.purgeExpiredKeys()).isEqualTo(1);
    }

    private static IdempotentRequest request(String clientId, String hash) {
        return new IdempotentRequest(clientId, "key-1", hash);
    }
}
