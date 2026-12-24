package com.example.point.service.domain;

import java.time.Instant;

/**
 * 1 回の付与で生まれたポイントのまとまり（設計資料 4章）。
 *
 * <p>available と reserved は台帳から再計算できるキャッシュで、更新は
 * {@code Ledger} が記帳と同時に行う。
 */
public record Lot(
        long id,
        String userId,
        Points granted,
        Points available,
        Points reserved,
        Instant expiresAt,
        GrantSource source) {

    /** 期限の判定はここだけで行う。expiresAt ちょうどから無効（設計資料 7章）。 */
    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isUsableAt(Instant now) {
        return !available.isZero() && !isExpiredAt(now);
    }
}
