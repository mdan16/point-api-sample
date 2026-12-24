package com.example.point.infrastructure;

import com.example.point.service.repository.IntegrityRepository;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 設計資料 9章の SQL をそのまま使う。 */
@Repository
class JdbcIntegrityRepository implements IntegrityRepository {

    private final JdbcClient jdbc;

    JdbcIntegrityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Long> findUnbalancedTransactions() {
        return jdbc.sql("""
                SELECT DISTINCT transaction_id FROM (
                  SELECT transaction_id FROM entries GROUP BY transaction_id, lot_id HAVING sum(amount) <> 0
                ) unbalanced
                """).query(Long.class).list();
    }

    @Override
    public List<Long> findLotsOutOfSync() {
        return jdbc.sql("""
                SELECT l.id
                  FROM lots l LEFT JOIN entries e ON e.lot_id = l.id
                 GROUP BY l.id, l.available, l.reserved
                HAVING l.available <> coalesce(sum(CASE WHEN e.account = 'AVAILABLE' THEN e.amount END), 0)
                    OR l.reserved  <> coalesce(sum(CASE WHEN e.account = 'RESERVED'  THEN e.amount END), 0)
                """).query(Long.class).list();
    }

    @Override
    public List<String> findUsersWithReservationMismatch() {
        return jdbc.sql("""
                SELECT w.user_id
                  FROM wallets w
                 WHERE (SELECT coalesce(sum(reserved), 0) FROM lots l WHERE l.user_id = w.user_id)
                    <> (SELECT coalesce(sum(amount), 0) FROM reservations r
                         WHERE r.user_id = w.user_id AND r.status = 'ACTIVE')
                """).query(String.class).list();
    }
}
