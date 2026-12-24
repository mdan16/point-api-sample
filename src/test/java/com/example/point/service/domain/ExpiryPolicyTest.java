package com.example.point.service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("7章 expires_at は「この時刻から無効」")
class ExpiryPolicyTest {

    private final ExpiryPolicy policy = new ExpiryPolicy(Period.ofYears(1), ZoneId.of("Asia/Tokyo"));

    @Test
    @DisplayName("「2027年1月31日まで有効」なら 2027-02-01T00:00:00+09:00 から無効")
    void 最終有効日の翌日0時を境界にする() {
        assertThat(policy.expiresAt(LocalDate.of(2027, 1, 31), Instant.parse("2027-01-01T00:00:00Z")))
                .isEqualTo(Instant.parse("2027-01-31T15:00:00Z"));
    }

    @Test
    @DisplayName("13章 指定がなければ、日本時間の付与日から1年後の日末まで")
    void 既定の期限() {
        Instant grantedAt = Instant.parse("2027-01-14T15:00:00Z"); // 日本時間 1/15 0:00

        assertThat(policy.expiresAt(null, grantedAt)).isEqualTo(Instant.parse("2028-01-15T15:00:00Z"));
    }

    @Test
    void すでに過ぎた日は指定できない() {
        assertThatThrownBy(() -> policy.expiresAt(LocalDate.of(2027, 1, 14), Instant.parse("2027-01-14T15:00:00Z")))
                .extracting("code").isEqualTo(ErrorCode.INVALID_EXPIRY);
    }
}
