package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("5.2 予約してから確定する")
class ReservationServiceTest extends IntegrationTest {

    @Autowired ReservationService reservationService;

    @Test
    void 予約すると利用可能から予約中へ移る() {
        grant(100, JAN_31);
        grant(200, MAR_31);

        Reservation reservation = reservationService.reserve(USER, new Points(150));

        assertThat(reservation.status()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(reservation.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(30)));
        assertBalance(150, 150);
    }

    @Test
    @DisplayName("5.1 残高が足りなければ何も記帳しない")
    void 残高不足() {
        grant(100, JAN_31);

        assertCode(() -> reservationService.reserve(USER, new Points(101)), ErrorCode.INSUFFICIENT_BALANCE);
        assertCode(() -> reservationService.reserve("unknown", new Points(1)), ErrorCode.INSUFFICIENT_BALANCE);

        assertThat(countRows("transactions")).isEqualTo(1);
        assertThat(countRows("wallets")).as("存在しないユーザーのウォレットも残らない").isEqualTo(1);
        assertBalance(100, 0);
    }

    @Test
    void 決済に成功したら確定し_利用済みになる() {
        grant(200, JAN_31);
        Reservation reservation = reservationService.reserve(USER, new Points(150));

        reservationService.capture(reservation.id(), null);

        assertBalance(50, 0);
        assertThat(ledgerTotal(Account.REDEEMED)).isEqualTo(150);
    }

    @Test
    void 決済に失敗したら解放し_元のロットに戻る() {
        grant(200, JAN_31);
        Reservation reservation = reservationService.reserve(USER, new Points(150));

        assertThat(reservationService.release(reservation.id()).status()).isEqualTo(ReservationStatus.RELEASED);

        assertBalance(200, 0);
    }

    @Test
    void 予約額より少なく確定すると_期限の近い分から確定し_残りは同時に解放する() {
        grant(100, JAN_31);
        grant(200, MAR_31);
        Reservation reservation = reservationService.reserve(USER, new Points(150));

        Capture capture = reservationService.capture(reservation.id(), new Points(120));

        assertThat(capture.captured()).isEqualTo(new Points(120));
        assertThat(capture.released()).isEqualTo(new Points(30));
        assertBalance(180, 0);
        assertThat(walletQueryService.balance(USER).expiring())
                .as("1/31 のロットは使い切り、3/31 のロットに戻る")
                .extracting(Balance.Expiring::amount).containsExactly(new Points(180));
    }

    @Test
    void 終わった予約は確定も解放もできない() {
        grant(100, JAN_31);
        UUID id = reservationService.reserve(USER, new Points(50)).id();
        reservationService.capture(id, null);

        assertCode(() -> reservationService.capture(id, null), ErrorCode.RESERVATION_NOT_ACTIVE);
        assertCode(() -> reservationService.release(id), ErrorCode.RESERVATION_NOT_ACTIVE);
        assertBalance(50, 0);
    }

    @Test
    void 存在しない予約は見つからない() {
        assertCode(() -> reservationService.capture(UUID.randomUUID(), null), ErrorCode.RESERVATION_NOT_FOUND);
    }

    @Test
    void 予約中にロットの期限が来ても_確定できる() {
        Lot lot = grant(100, JAN_31);
        clock.setTo(lot.expiresAt().minusSeconds(60));
        Reservation reservation = reservationService.reserve(USER, new Points(100));
        clock.setTo(lot.expiresAt());

        reservationService.capture(reservation.id(), null);

        assertThat(ledgerTotal(Account.REDEEMED)).isEqualTo(100);
    }

    @Test
    void 予約中にロットの期限が来て解放されたら_もう使えない() {
        Lot lot = grant(100, JAN_31);
        clock.setTo(lot.expiresAt().minusSeconds(60));
        Reservation reservation = reservationService.reserve(USER, new Points(100));
        clock.setTo(lot.expiresAt());

        reservationService.release(reservation.id());

        assertBalance(0, 0);
    }

    @Test
    void 期限切れの処理は_期限前の予約と_すでに終わった予約には何もしない() {
        grant(100, JAN_31);
        UUID active = reservationService.reserve(USER, new Points(30)).id();
        UUID captured = reservationService.reserve(USER, new Points(50)).id();
        reservationService.capture(captured, null);

        assertThat(reservationService.releaseIfTimedOut(active)).as("期限前").isFalse();
        clock.advance(Duration.ofMinutes(30));
        assertThat(reservationService.releaseIfTimedOut(captured)).as("確定済み").isFalse();
        assertBalance(20, 30);

        assertThat(reservationService.releaseIfTimedOut(active)).as("期限切れ").isTrue();
        assertBalance(50, 0);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(PointException.class).extracting("code").isEqualTo(code);
    }
}
