package com.example.point.service.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * 期限の近いロットから引き当てる（FEFO。設計資料 5.1）。
 *
 * <p>期間限定ポイントのように、後から付与されても先に切れるものがあるため、付与順（FIFO）にはしない。
 */
public class FefoAllocator {

    private static final Comparator<Lot> SOONEST_EXPIRY_FIRST =
            Comparator.comparing(Lot::expiresAt).thenComparing(Lot::id);

    public LotMovements allocate(List<Lot> lots, Points amount, Instant now) {
        LotMovements usable = new LotMovements(lots.stream()
                .filter(lot -> lot.isUsableAt(now))
                .sorted(SOONEST_EXPIRY_FIRST)
                .map(lot -> new LotMovement(lot.id(), lot.available()))
                .toList());
        if (amount.isGreaterThan(usable.total())) {
            throw new PointException(
                    ErrorCode.INSUFFICIENT_BALANCE,
                    "残高が不足しています。利用可能: %d、要求: %d".formatted(usable.total().value(), amount.value()));
        }
        return usable.take(amount);
    }
}
