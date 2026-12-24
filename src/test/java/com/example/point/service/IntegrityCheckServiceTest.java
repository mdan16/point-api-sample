package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.point.service.domain.Lot;
import com.example.point.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("9章 台帳が壊れたら検出できる")
class IntegrityCheckServiceTest extends IntegrationTest {

    @Test
    void キャッシュだけが書き換わると検出する() {
        Lot lot = grant(100, JAN_31);
        jdbc.sql("UPDATE lots SET available = 90").update();

        assertThat(integrityCheckService.check().violations()).containsExactly("台帳と一致しないロット: " + lot.id());

        jdbc.sql("UPDATE lots SET available = 100").update();
    }

    @Test
    void 予約の記録がないのに予約中の額があると検出する() {
        grant(100, JAN_31);
        jdbc.sql("UPDATE lots SET available = 90, reserved = 10").update();

        assertThat(integrityCheckService.check().violations()).contains("予約と一致しないユーザー: " + USER);

        jdbc.sql("UPDATE lots SET available = 100, reserved = 0").update();
    }
}
