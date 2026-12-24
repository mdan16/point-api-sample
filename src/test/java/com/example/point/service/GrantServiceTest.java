package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("付与と残高照会")
class GrantServiceTest extends IntegrationTest {

    private static final GrantSource ORDER_1 = new GrantSource("ORDER", "order-1");

    @Test
    @DisplayName("3章 付与すると ISSUED から AVAILABLE へ動き、残高に反映される")
    void 付与() {
        Lot lot = grant(100, JAN_31);

        assertThat(lot.expiresAt()).isEqualTo(Instant.parse("2027-01-31T15:00:00Z"));
        assertBalance(100, 0);
        assertThat(ledgerTotal(Account.ISSUED)).isEqualTo(-100);
        assertThat(ledgerTotal(Account.AVAILABLE)).isEqualTo(100);
    }

    @Test
    @DisplayName("7章 失効バッチが動いていなくても、期限を過ぎた瞬間に残高から消える")
    void 期限切れは残高に含めない() {
        Lot lot = grant(100, JAN_31);
        grant(200, MAR_31);

        clock.setTo(lot.expiresAt().minusNanos(1000));
        assertBalance(300, 0);
        clock.setTo(lot.expiresAt());
        assertBalance(200, 0);
    }

    @Test
    @DisplayName("11章 残高は期限ごとの内訳を、期限の近い順に返す")
    void 期限ごとの内訳() {
        grant(200, MAR_31);
        grant(60, JAN_31);
        grant(40, JAN_31);

        assertThat(walletQueryService.balance(USER).expiring()).containsExactly(
                new Balance.Expiring(new Points(100), Instant.parse("2027-01-31T15:00:00Z")),
                new Balance.Expiring(new Points(200), Instant.parse("2027-03-31T15:00:00Z")));
    }

    @Test
    void 付与されたことのないユーザーの残高は0() {
        assertBalance(0, 0);
    }

    @Nested
    @DisplayName("6章 同じ付与元からは 1 回しか付与しない")
    class SameSource {

        @Test
        void 内容が同じなら_最初の付与を返して記帳は増やさない() {
            Lot first = grantService.grant(command(USER, 100, JAN_31));
            Lot second = grantService.grant(command(USER, 100, JAN_31));

            assertThat(second.id()).isEqualTo(first.id());
            assertThat(countRows("transactions")).isEqualTo(1);
            assertBalance(100, 0);
        }

        @Test
        void 期限を省略した依頼を翌日に再送しても_同じ付与とみなす() {
            Lot first = grantService.grant(command(USER, 100, null));
            clock.advance(java.time.Duration.ofDays(1));

            assertThat(grantService.grant(command(USER, 100, null)).expiresAt()).isEqualTo(first.expiresAt());
        }

        @Test
        void 額_ユーザー_期限のどれかが違えば拒否する() {
            grantService.grant(command(USER, 100, JAN_31));

            for (GrantCommand different : new GrantCommand[] {
                command(USER, 101, JAN_31), command("user-2", 100, JAN_31), command(USER, 100, MAR_31)}) {
                assertThatThrownBy(() -> grantService.grant(different))
                        .extracting("code").isEqualTo(ErrorCode.GRANT_SOURCE_CONFLICT);
            }
            assertBalance(100, 0);
        }

        private GrantCommand command(String userId, long amount, LocalDate lastValidDate) {
            return new GrantCommand(userId, new Points(amount), lastValidDate, ORDER_1);
        }
    }
}
