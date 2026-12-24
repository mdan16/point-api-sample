package com.example.point.service.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * ロットごとの移動量を、消費する順に並べたもの。
 *
 * <p>引当・部分確定・返還は、どれも「並びの先頭から指定額を取る」操作に帰着する。
 * 違うのは並べ方だけなので、端数の計算はこのクラスに集約する。
 */
public record LotMovements(List<LotMovement> values) {

    public LotMovements {
        values = List.copyOf(values);
    }

    public static LotMovements of(LotMovement... values) {
        return new LotMovements(List.of(values));
    }

    public Points total() {
        return values.stream().map(LotMovement::amount).reduce(Points.ZERO, Points::plus);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** 先頭から amount 分を取り出す。 */
    public LotMovements take(Points amount) {
        requireWithinTotal(amount);
        List<LotMovement> taken = new ArrayList<>();
        Points remaining = amount;
        for (LotMovement movement : values) {
            if (remaining.isZero()) {
                break;
            }
            Points part = movement.amount().min(remaining);
            taken.add(new LotMovement(movement.lotId(), part));
            remaining = remaining.minus(part);
        }
        return new LotMovements(taken);
    }

    /** 先頭から amount 分を除いた残り。 */
    public LotMovements drop(Points amount) {
        return minus(take(amount));
    }

    /** ロットごとに差し引く。0 になったロットは除く。 */
    public LotMovements minus(LotMovements other) {
        Map<Long, Points> subtrahend = other.values.stream()
                .collect(Collectors.toMap(LotMovement::lotId, LotMovement::amount, Points::plus));
        List<LotMovement> result = new ArrayList<>();
        for (LotMovement movement : values) {
            Points left = movement.amount().minus(subtrahend.getOrDefault(movement.lotId(), Points.ZERO));
            if (!left.isZero()) {
                result.add(new LotMovement(movement.lotId(), left));
            }
        }
        return new LotMovements(result);
    }

    public LotMovements reversed() {
        return new LotMovements(values.reversed());
    }

    private void requireWithinTotal(Points amount) {
        if (amount.isGreaterThan(total())) {
            throw new IllegalArgumentException("合計 " + total().value() + " を超えています: " + amount.value());
        }
    }
}
