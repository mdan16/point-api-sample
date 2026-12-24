package com.example.point.service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("5.1 期限の近いロットから引き当てる")
class FefoAllocatorTest {

    private static final Instant NOW = Instant.parse("2027-01-15T00:00:00Z");
    private static final Instant JAN_END = Instant.parse("2027-01-31T15:00:00Z");
    private static final Instant MAR_END = Instant.parse("2027-03-31T15:00:00Z");

    private final FefoAllocator allocator = new FefoAllocator();

    @Test
    void 付与順ではなく期限の近い順に使う() {
        Lot grantedFirst = lot(1, 200, MAR_END);
        Lot grantedLater = lot(2, 100, JAN_END);

        assertThat(allocator.allocate(List.of(grantedFirst, grantedLater), new Points(150), NOW))
                .isEqualTo(LotMovements.of(
                        new LotMovement(2, new Points(100)), new LotMovement(1, new Points(50))));
    }

    @Test
    void 期限が同じならID順に使う() {
        assertThat(allocator.allocate(List.of(lot(2, 10, JAN_END), lot(1, 10, JAN_END)), new Points(5), NOW))
                .isEqualTo(LotMovements.of(new LotMovement(1, new Points(5))));
    }

    @Test
    void 期限の時刻ちょうどから使えない() {
        List<Lot> lots = List.of(lot(1, 100, JAN_END));

        assertThat(allocator.allocate(lots, new Points(100), JAN_END.minusNanos(1)).total()).isEqualTo(new Points(100));
        assertThatThrownBy(() -> allocator.allocate(lots, new Points(1), JAN_END))
                .extracting("code").isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
    }

    @Test
    void 有効なロットの合計が足りなければ残高不足になる() {
        assertThatThrownBy(() -> allocator.allocate(List.of(lot(1, 100, JAN_END)), new Points(101), NOW))
                .isInstanceOf(PointException.class)
                .extracting("code").isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
    }

    private static Lot lot(long id, long available, Instant expiresAt) {
        return new Lot(id, "u", new Points(available), new Points(available), Points.ZERO, expiresAt,
                new GrantSource("ORDER", "o-" + id));
    }
}
