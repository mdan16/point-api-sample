package com.example.point.service.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * ポイントの予約（設計資料 5.2）。
 *
 * <p>状態の変わる業務データであり、金額の根拠は台帳の RESERVE 取引にある（設計資料 4章）。
 * ACTIVE からの遷移だけを許す。
 */
public record Reservation(
        UUID id, String userId, long reserveTransactionId, Points amount, ReservationStatus status, Instant expiresAt) {

    public static Reservation start(String userId, long reserveTransactionId, Points amount, Instant expiresAt) {
        return new Reservation(
                UUID.randomUUID(), userId, reserveTransactionId, amount, ReservationStatus.ACTIVE, expiresAt);
    }

    /**
     * 確定する。期限は時刻で判定し、自動解放の処理が遅れていても結果が変わらないようにする。
     */
    public Reservation capture(Points captured, Instant now) {
        requireActive();
        if (isTimedOutAt(now)) {
            throw new PointException(ErrorCode.RESERVATION_NOT_ACTIVE, "予約の期限が切れています");
        }
        if (captured.isGreaterThan(amount)) {
            throw new PointException(ErrorCode.CAPTURE_EXCEEDS_RESERVATION, "予約額を超えて確定できません");
        }
        return withStatus(ReservationStatus.CAPTURED);
    }

    public Reservation release() {
        requireActive();
        return withStatus(ReservationStatus.RELEASED);
    }

    public boolean isTimedOutAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isActive() {
        return status == ReservationStatus.ACTIVE;
    }

    private void requireActive() {
        if (!isActive()) {
            throw new PointException(ErrorCode.RESERVATION_NOT_ACTIVE, "予約はすでに終了しています: " + status);
        }
    }

    private Reservation withStatus(ReservationStatus next) {
        return new Reservation(id, userId, reserveTransactionId, amount, next, expiresAt);
    }
}
