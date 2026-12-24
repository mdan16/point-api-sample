package com.example.point.service.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * ユーザーの残高。保存せず、ロットから毎回求める（設計資料 4章）。
 * 期限を過ぎた瞬間に、失効の記帳を待たずに正しい値になる（設計資料 7章）。
 *
 * @param expiring 利用可能な分の、期限ごとの内訳（期限の近い順）
 */
public record Balance(Points available, Points reserved, List<Expiring> expiring) {

    public record Expiring(Points amount, Instant expiresAt) {}

    public static Balance of(List<Lot> lots, Instant now) {
        SortedMap<Instant, Points> byExpiry = new TreeMap<>();
        Points reserved = Points.ZERO;
        for (Lot lot : lots) {
            reserved = reserved.plus(lot.reserved());
            if (lot.isUsableAt(now)) {
                byExpiry.merge(lot.expiresAt(), lot.available(), Points::plus);
            }
        }
        List<Expiring> expiring = byExpiry.entrySet().stream()
                .map((Map.Entry<Instant, Points> e) -> new Expiring(e.getValue(), e.getKey()))
                .toList();
        return new Balance(
                expiring.stream().map(Expiring::amount).reduce(Points.ZERO, Points::plus), reserved, expiring);
    }
}
