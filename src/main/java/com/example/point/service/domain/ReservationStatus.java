package com.example.point.service.domain;

/** 予約の状態（設計資料 5.2 の状態遷移図）。 */
public enum ReservationStatus {
    ACTIVE,
    CAPTURED,
    RELEASED
}
