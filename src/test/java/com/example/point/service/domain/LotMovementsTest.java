package com.example.point.service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ロットごとの移動量の並び")
class LotMovementsTest {

    private static final LotMovements A100_B50 = LotMovements.of(move(1, 100), move(2, 50));

    @Test
    void 先頭から指定額を取り出し_残りと分けられる() {
        assertThat(A100_B50.take(new Points(120))).isEqualTo(LotMovements.of(move(1, 100), move(2, 20)));
        assertThat(A100_B50.drop(new Points(120))).isEqualTo(LotMovements.of(move(2, 30)));
    }

    @Test
    void 全額を取り出すと残りは空になる() {
        assertThat(A100_B50.take(new Points(150))).isEqualTo(A100_B50);
        assertThat(A100_B50.drop(new Points(150)).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("8章 返還できる額は、ロットごとの利用額から返還済み額を引いたもの")
    void ロットごとに差し引ける() {
        assertThat(A100_B50.minus(LotMovements.of(move(2, 30))))
                .isEqualTo(LotMovements.of(move(1, 100), move(2, 20)));
        assertThat(A100_B50.minus(LotMovements.of(move(2, 50)))).isEqualTo(LotMovements.of(move(1, 100)));
    }

    @Test
    void 逆順にできる() {
        assertThat(A100_B50.reversed()).isEqualTo(LotMovements.of(move(2, 50), move(1, 100)));
    }

    private static LotMovement move(long lotId, long amount) {
        return new LotMovement(lotId, new Points(amount));
    }
}
