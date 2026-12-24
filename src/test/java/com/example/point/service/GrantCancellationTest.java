package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("8章 付与の取り消し")
class GrantCancellationTest extends IntegrationTest {

    @Autowired ReservationService reservationService;

    @Test
    void 使われていなければ全額を取り消し_発行額から戻す() {
        Lot lot = grant(100, JAN_31);

        assertThat(grantService.cancel(lot.id())).isEqualTo(result(lot, 100, 0));

        assertBalance(0, 0);
        assertThat(ledgerTotal(Account.ISSUED)).isZero();
    }

    @Test
    void 一部が使われていれば_残っている分だけ取り消し_不足額を返す() {
        Lot lot = grant(100, JAN_31);
        reservationService.capture(reservationService.reserve(USER, new Points(30)).id(), null);

        assertThat(grantService.cancel(lot.id())).isEqualTo(result(lot, 70, 30));

        assertBalance(0, 0);
    }

    @Test
    void 他の付与分には影響しない() {
        Lot lot = grant(100, JAN_31);
        grant(200, MAR_31);
        reservationService.capture(reservationService.reserve(USER, new Points(100)).id(), null);

        assertThat(grantService.cancel(lot.id())).isEqualTo(result(lot, 0, 100));

        assertBalance(200, 0);
    }

    @Test
    void 予約中の分は不足額に含め_解放された後に再度取り消せる() {
        Lot lot = grant(100, JAN_31);
        UUID reservationId = reservationService.reserve(USER, new Points(30)).id();

        assertThat(grantService.cancel(lot.id())).isEqualTo(result(lot, 70, 30));

        reservationService.release(reservationId);
        assertBalance(30, 0);
        assertThat(grantService.cancel(lot.id())).isEqualTo(result(lot, 30, 0));
        assertBalance(0, 0);
    }

    @Test
    void 存在しない付与は見つからない() {
        assertThatThrownBy(() -> grantService.cancel(9999)).extracting("code").isEqualTo(ErrorCode.GRANT_NOT_FOUND);
    }

    private static GrantCancellation result(Lot lot, long cancelled, long shortfall) {
        return new GrantCancellation(lot.id(), new Points(cancelled), new Points(shortfall));
    }
}
