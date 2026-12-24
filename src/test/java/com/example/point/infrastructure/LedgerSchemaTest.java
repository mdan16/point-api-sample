package com.example.point.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.point.service.domain.Account;
import com.example.point.service.domain.Lot;
import com.example.point.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

@DisplayName("4章 アプリに誤りがあっても、DB が台帳を守る")
class LedgerSchemaTest extends IntegrationTest {

    @Autowired TransactionTemplate transactionTemplate;

    @Test
    void 明細と取引は変更も削除もできない() {
        grant(100, JAN_31);

        for (String sql : new String[] {
            "UPDATE entries SET amount = 1", "DELETE FROM entries",
            "UPDATE transactions SET type = 'EXPIRE'", "DELETE FROM transactions"}) {
            assertThatThrownBy(() -> jdbc.sql(sql).update()).as(sql).hasMessageContaining("append-only");
        }
    }

    @Test
    void 片側だけの明細はコミット時に拒否される() {
        Lot lot = grant(100, JAN_31);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> insertEntry(lot, "AVAILABLE", 1)))
                .hasStackTraceContaining("unbalanced transaction");
        assertThat(ledgerTotal(Account.AVAILABLE)).isEqualTo(100);
    }

    @Test
    void 両側が揃えば_途中で合計が0でなくてもコミットできる() {
        Lot lot = grant(100, JAN_31);

        transactionTemplate.executeWithoutResult(tx -> {
            insertEntry(lot, "ISSUED", -1); // この時点では合計が 0 でない
            insertEntry(lot, "EXPIRED", 1);
        });

        assertThat(ledgerTotal(Account.EXPIRED)).isEqualTo(1);
    }

    @Test
    void ロットの残高はマイナスにも付与額超えにもできない() {
        grant(100, JAN_31);

        assertThatThrownBy(() -> jdbc.sql("UPDATE lots SET available = -1").update()).hasMessageContaining("check");
        assertThatThrownBy(() -> jdbc.sql("UPDATE lots SET reserved = 1").update()).hasMessageContaining("check");
    }

    private void insertEntry(Lot lot, String account, long amount) {
        jdbc.sql("INSERT INTO entries (transaction_id, lot_id, account, amount) SELECT max(id), ?, ?, ? FROM transactions")
                .params(lot.id(), account, amount).update();
    }
}
