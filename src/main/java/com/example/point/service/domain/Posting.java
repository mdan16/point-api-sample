package com.example.point.service.domain;

import java.util.List;
import java.util.stream.Stream;

/**
 * 台帳に追記する 1 つの取引（設計資料 3章）。
 *
 * <p>明細は移動量から必ず 2 行 1 組で作る。合計が 0 にならない取引は組み立てられない。
 *
 * @param relatedTransactionId 元の取引。ない場合は null
 */
public record Posting(TransactionType type, String userId, Long relatedTransactionId, LotMovements movements) {

    public Posting {
        if (movements.isEmpty()) {
            throw new IllegalArgumentException("動かすポイントがありません");
        }
    }

    public static Posting of(TransactionType type, String userId, LotMovements movements) {
        return new Posting(type, userId, null, movements);
    }

    public static Posting relatedTo(
            long relatedTransactionId, TransactionType type, String userId, LotMovements movements) {
        return new Posting(type, userId, relatedTransactionId, movements);
    }

    public List<Entry> entries() {
        return movements.values().stream()
                .flatMap(m -> Stream.of(
                        new Entry(m.lotId(), type.from(), -m.amount().value()),
                        new Entry(m.lotId(), type.to(), m.amount().value())))
                .toList();
    }
}
