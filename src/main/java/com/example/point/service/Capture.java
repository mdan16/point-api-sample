package com.example.point.service;

import com.example.point.service.domain.Points;
import java.util.UUID;

/**
 * 確定の結果。
 *
 * @param transactionId 返還するときに指定する取引 ID
 * @param released 部分確定で解放された残り
 */
public record Capture(long transactionId, UUID reservationId, Points captured, Points released) {}
