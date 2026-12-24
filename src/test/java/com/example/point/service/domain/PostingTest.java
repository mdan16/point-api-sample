package com.example.point.service.domain;

import static com.example.point.service.domain.Account.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("3章 ポイントの動きを5つの勘定で表す")
class PostingTest {

    private static final LotMovements MOVEMENTS =
            LotMovements.of(new LotMovement(1, new Points(100)), new LotMovement(2, new Points(50)));

    @ParameterizedTest(name = "{0} は {1} から {2} へ動かす")
    @CsvSource({
        "GRANT,        ISSUED,    AVAILABLE",
        "GRANT_CANCEL, AVAILABLE, ISSUED",
        "RESERVE,      AVAILABLE, RESERVED",
        "CAPTURE,      RESERVED,  REDEEMED",
        "RELEASE,      RESERVED,  AVAILABLE",
        "REFUND,       REDEEMED,  AVAILABLE",
        "EXPIRE,       AVAILABLE, EXPIRED",
    })
    void 取引の種類が移動の向きを決める(TransactionType type, Account from, Account to) {
        assertThat(type.from()).isEqualTo(from);
        assertThat(type.to()).isEqualTo(to);
    }

    @Test
    void 移動元をマイナス_移動先をプラスとしてロットごとに記録する() {
        Posting posting = Posting.of(TransactionType.RESERVE, "u", MOVEMENTS);

        assertThat(posting.entries()).containsExactly(
                new Entry(1, AVAILABLE, -100), new Entry(1, RESERVED, 100),
                new Entry(2, AVAILABLE, -50), new Entry(2, RESERVED, 50));
    }

    @ParameterizedTest
    @EnumSource(TransactionType.class)
    void どの取引でも明細の合計は0になる(TransactionType type) {
        assertThat(Posting.of(type, "u", MOVEMENTS).entries().stream().mapToLong(Entry::amount).sum()).isZero();
    }

    @Test
    void 動かすポイントがない取引は作れない() {
        assertThatThrownBy(() -> Posting.of(TransactionType.EXPIRE, "u", LotMovements.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
