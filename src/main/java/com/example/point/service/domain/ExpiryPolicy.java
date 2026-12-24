package com.example.point.service.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;

/**
 * 有効期限の決め方（設計資料 7章、13章）。
 *
 * <p>「何日まで有効か」を「この時刻から無効」へ変換する唯一の場所。境界の定義が混ざると 1 日ずれるため。
 */
public record ExpiryPolicy(Period defaultValidity, ZoneId zone) {

    /** @param lastValidDate 最終有効日。null なら既定の期間を使う */
    public Instant expiresAt(LocalDate lastValidDate, Instant grantedAt) {
        LocalDate lastDate =
                lastValidDate != null ? lastValidDate : LocalDate.ofInstant(grantedAt, zone).plus(defaultValidity);
        Instant expiresAt = lastDate.plusDays(1).atStartOfDay(zone).toInstant();
        if (!expiresAt.isAfter(grantedAt)) {
            throw new PointException(ErrorCode.INVALID_EXPIRY, "有効期限がすでに過ぎています: " + lastDate);
        }
        return expiresAt;
    }
}
