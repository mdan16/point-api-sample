package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("8章 利用の返還")
class RefundServiceTest extends IntegrationTest {

    @Autowired RefundService refundService;
    @Autowired ReservationService reservationService;
    @Autowired ExpirationBatchService batch;

    @Test
    void 期限の遠いロットから戻す() {
        grant(100, JAN_31);
        Lot later = grant(200, MAR_31);
        long captureId = use(150); // 1/31 から 100、3/31 から 50

        refundService.refund(captureId, new Points(30));

        assertThat(walletQueryService.balance(USER).expiring())
                .containsExactly(new Balance.Expiring(new Points(180), later.expiresAt()));
    }

    @Test
    void 分割して返還でき_戻し終わったロットの次は手前のロットへ戻る() {
        Lot sooner = grant(100, JAN_31);
        Lot later = grant(200, MAR_31);
        long captureId = use(150);

        refundService.refund(captureId, new Points(30));
        refundService.refund(captureId, new Points(120));

        assertThat(walletQueryService.balance(USER).expiring()).containsExactly(
                new Balance.Expiring(new Points(100), sooner.expiresAt()),
                new Balance.Expiring(new Points(200), later.expiresAt()));
        assertThat(ledgerTotal(Account.REDEEMED)).isZero();
    }

    @Test
    void 利用額から返還済み額を引いた分までしか返せない() {
        grant(200, JAN_31);
        long captureId = use(150);
        refundService.refund(captureId, new Points(100));

        assertThatThrownBy(() -> refundService.refund(captureId, new Points(51)))
                .extracting("code").isEqualTo(ErrorCode.REFUND_EXCEEDS_CAPTURE);
        assertBalance(150, 0);
    }

    @Test
    void 確定した取引だけを返還できる() {
        grant(200, JAN_31);
        long reserveId = reservationService.reserve(USER, new Points(10)).reserveTransactionId();

        for (long id : new long[] {reserveId, 9999}) {
            assertThatThrownBy(() -> refundService.refund(id, new Points(1)))
                    .extracting("code").isEqualTo(ErrorCode.CAPTURE_NOT_FOUND);
        }
    }

    @Test
    void 期限切れのロットへ戻した分は使えず_次のバッチで失効する() {
        Lot lot = grant(100, JAN_31);
        long captureId = use(100);
        clock.setTo(lot.expiresAt());

        refundService.refund(captureId, new Points(40));
        assertBalance(0, 0);

        batch.run();
        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(40);
    }

    private long use(long amount) {
        return reservationService.capture(reservationService.reserve(USER, new Points(amount)).id(), null).transactionId();
    }
}
