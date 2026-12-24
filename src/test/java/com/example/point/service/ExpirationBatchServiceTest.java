package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("7章 失効させる / 5.2 予約の期限切れ")
class ExpirationBatchServiceTest extends IntegrationTest {

    @Autowired ExpirationBatchService batch;
    @Autowired ReservationService reservationService;

    @Test
    void 期限を過ぎたロットの残りを失効として記帳する() {
        Lot expired = grant(100, JAN_31);
        grant(200, MAR_31);
        clock.setTo(expired.expiresAt());

        assertThat(batch.run()).isEqualTo(new ExpirationBatchService.Result(0, 1));

        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(100);
        assertBalance(200, 0);
    }

    @Test
    void 再実行しても二重に失効しない() {
        clock.setTo(grant(100, JAN_31).expiresAt());
        batch.run();

        assertThat(batch.run()).isEqualTo(new ExpirationBatchService.Result(0, 0));

        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(100);
    }

    @Test
    void 予約中の分は失効させない() {
        Lot lot = grant(100, JAN_31);
        clock.setTo(lot.expiresAt().minusSeconds(60));
        reservationService.reserve(USER, new Points(70));
        clock.setTo(lot.expiresAt());

        batch.run();

        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(30);
        assertBalance(0, 70);
    }

    @Test
    void 期限を過ぎた予約を解放し_ポイントの塩漬けを防ぐ() {
        grant(100, JAN_31);
        UUID id = reservationService.reserve(USER, new Points(70)).id();
        clock.advance(Duration.ofMinutes(30));

        assertThat(batch.run()).isEqualTo(new ExpirationBatchService.Result(1, 0));

        assertBalance(100, 0);
        assertThatThrownBy(() -> reservationService.capture(id, null))
                .extracting("code").isEqualTo(ErrorCode.RESERVATION_NOT_ACTIVE);
    }

    @Test
    void 予約とロットの期限が両方過ぎていれば_1回の実行で解放から失効まで進む() {
        Lot lot = grant(100, JAN_31);
        clock.setTo(lot.expiresAt().minusSeconds(60));
        reservationService.reserve(USER, new Points(100));
        clock.advance(Duration.ofMinutes(30));

        assertThat(batch.run()).isEqualTo(new ExpirationBatchService.Result(1, 1));

        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(100);
    }
}
