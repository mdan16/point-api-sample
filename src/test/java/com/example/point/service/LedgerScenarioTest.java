package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("台帳全体の振る舞い")
class LedgerScenarioTest extends IntegrationTest {

    @Autowired ReservationService reservationService;
    @Autowired RefundService refundService;
    @Autowired ExpirationBatchService batch;

    @Test
    @DisplayName("3章「記帳例」を上から順に実行すると、表のとおりの残高になる")
    void 記帳例() {
        grant(100, JAN_31);
        assertBalance(100, 0);
        Lot lotB = grant(200, MAR_31);
        assertBalance(300, 0);

        Reservation reservation = reservationService.reserve(USER, new Points(150));
        assertBalance(150, 150);
        Capture capture = reservationService.capture(reservation.id(), null);
        assertBalance(150, 0);
        refundService.refund(capture.transactionId(), new Points(30));
        assertBalance(180, 0);

        clock.setTo(lotB.expiresAt());
        batch.run();
        assertBalance(0, 0);

        assertThat(ledgerTotal(Account.ISSUED)).isEqualTo(-300);
        assertThat(ledgerTotal(Account.REDEEMED)).isEqualTo(120);
        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(180);
        assertThat(walletQueryService.history(USER, null, 100).transactions())
                .extracting(TransactionRecord::type)
                .containsExactly(TransactionType.EXPIRE, TransactionType.REFUND, TransactionType.CAPTURE,
                        TransactionType.RESERVE, TransactionType.GRANT, TransactionType.GRANT);
    }

    @Test
    @DisplayName("11章 履歴は新しい順に、カーソルで続きを読める")
    void 履歴のページング() {
        for (int amount = 1; amount <= 5; amount++) {
            grant(amount, JAN_31);
        }
        List<Long> amounts = new ArrayList<>();
        Long cursor = null;
        int pages = 0;
        do {
            var page = walletQueryService.history(USER, cursor, 2);
            page.transactions().forEach(t -> amounts.add(t.amount().value()));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(amounts).containsExactly(5L, 4L, 3L, 2L, 1L);
        assertThat(pages).isEqualTo(3);
    }

    @ParameterizedTest(name = "乱数の種 {0}")
    @ValueSource(longs = {1, 2, 3, 4, 5})
    @DisplayName("12章 ランダムな操作列を流しても、9章の検査がすべて 0 行")
    void ランダム操作(long seed) {
        Random random = new Random(seed);
        List<Long> grants = new ArrayList<>();
        List<UUID> reservations = new ArrayList<>();
        List<Long> captures = new ArrayList<>();
        int succeeded = 0;
        for (int i = 0; i < 300; i++) {
            try {
                Points amount = new Points(1 + random.nextInt(80));
                switch (random.nextInt(9)) {
                    case 0, 1 -> grants.add(grant(amount.value(),
                            clock.instant().atZone(java.time.ZoneId.of("Asia/Tokyo")).toLocalDate()
                                    .plusDays(random.nextInt(10))).id());
                    case 2, 3 -> reservations.add(reservationService.reserve(USER, amount).id());
                    case 4 -> captures.add(reservationService
                            .capture(pick(reservations, random), random.nextBoolean() ? amount : null).transactionId());
                    case 5 -> reservationService.release(pick(reservations, random));
                    case 6 -> refundService.refund(pick(captures, random), amount);
                    case 7 -> grantService.cancel(pick(grants, random));
                    default -> {
                        clock.advance(Duration.ofMinutes(random.nextInt(600)));
                        batch.run();
                    }
                }
                succeeded++;
            } catch (PointException | EmptyChoice rejected) {
                // 業務エラーになる操作も混ぜる。拒否された操作が台帳を壊さないことも確かめる
            }
            if (i % 20 == 0) {
                assertThat(integrityCheckService.check().violations()).as("操作 %d 回目", i).isEmpty();
            }
        }
        assertThat(succeeded).as("大半が拒否されてテストが空振りしていない").isGreaterThan(100);
        assertThat(captures).isNotEmpty();
    }

    private static <T> T pick(List<T> choices, Random random) {
        if (choices.isEmpty()) {
            throw new EmptyChoice();
        }
        return choices.get(random.nextInt(choices.size()));
    }

    private static class EmptyChoice extends RuntimeException {}
}
