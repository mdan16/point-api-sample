package com.example.point.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.point.service.GrantCommand;
import com.example.point.service.GrantService;
import com.example.point.service.IntegrityCheckService;
import com.example.point.service.WalletQueryService;
import com.example.point.service.domain.Account;
import com.example.point.service.domain.GrantSource;
import com.example.point.service.domain.Lot;
import com.example.point.service.domain.Points;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 結合テストの土台。設計資料 12章のとおり、<b>すべてのテストの最後で 9章の整合性検査を実行する</b>。
 */
@SpringBootTest(properties = "point.scheduling.enabled=false")
@Import({EmbeddedPostgresConfiguration.class, IntegrationTest.ClockConfiguration.class})
public abstract class IntegrationTest {

    protected static final String USER = "user-1";
    protected static final LocalDate JAN_31 = LocalDate.of(2027, 1, 31);
    protected static final LocalDate MAR_31 = LocalDate.of(2027, 3, 31);

    @Autowired protected MutableClock clock;
    @Autowired protected JdbcClient jdbc;
    @Autowired protected GrantService grantService;
    @Autowired protected WalletQueryService walletQueryService;
    @Autowired protected IntegrityCheckService integrityCheckService;

    @BeforeEach
    void resetState() {
        clock.reset();
        jdbc.sql("TRUNCATE wallets, idempotency_keys RESTART IDENTITY CASCADE").update();
    }

    @AfterEach
    void 台帳の整合性が保たれている() {
        assertThat(integrityCheckService.check().violations()).isEmpty();
    }

    protected Lot grant(long amount, LocalDate lastValidDate) {
        return grant(USER, amount, lastValidDate);
    }

    protected Lot grant(String userId, long amount, LocalDate lastValidDate) {
        return grantService.grant(new GrantCommand(
                userId, new Points(amount), lastValidDate, new GrantSource("TEST", UUID.randomUUID().toString())));
    }

    protected void assertBalance(long available, long reserved) {
        var balance = walletQueryService.balance(USER);
        assertThat(balance.available()).as("利用可能").isEqualTo(new Points(available));
        assertThat(balance.reserved()).as("予約中").isEqualTo(new Points(reserved));
    }

    protected long ledgerTotal(Account account) {
        return jdbc.sql("SELECT coalesce(sum(amount), 0) FROM entries WHERE account = ?")
                .param(account.name()).query(Long.class).single();
    }

    protected long countRows(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
