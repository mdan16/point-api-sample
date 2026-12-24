package com.example.point.service;

import java.time.Duration;

/**
 * 一時的なデータを保持する長さ（設計資料 5.2、6.1、13章）。
 *
 * @param reservationTtl 予約が自動解放されるまでの時間
 * @param idempotencyKey 冪等キーを残す時間
 */
public record RetentionPolicy(Duration reservationTtl, Duration idempotencyKey) {}
