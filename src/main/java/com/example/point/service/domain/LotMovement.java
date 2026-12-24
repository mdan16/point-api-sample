package com.example.point.service.domain;

/** 1 つのロットから動かす量。 */
public record LotMovement(long lotId, Points amount) {

    public LotMovement {
        if (amount.isZero()) {
            throw new IllegalArgumentException("移動量は 1 以上です");
        }
    }
}
