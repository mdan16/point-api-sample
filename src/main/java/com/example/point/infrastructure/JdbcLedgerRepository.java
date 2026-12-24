package com.example.point.infrastructure;

import com.example.point.service.domain.Entry;
import com.example.point.service.domain.LotMovement;
import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionRecord;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LedgerRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLedgerRepository implements LedgerRepository {

    /** 移動先の明細（正の行）だけを合計すると、取引が動かした量になる。 */
    private static final String SELECT_TRANSACTION = """
            SELECT t.id, t.user_id, t.type, t.related_transaction_id, t.created_at,
                   (SELECT sum(e.amount) FROM entries e WHERE e.transaction_id = t.id AND e.amount > 0) AS amount
              FROM transactions t
            """;

    private final JdbcClient jdbc;

    JdbcLedgerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long append(Posting posting) {
        long transactionId = jdbc.sql("""
                        INSERT INTO transactions (user_id, type, related_transaction_id)
                        VALUES (:userId, :type, :relatedId) RETURNING id
                        """)
                .param("userId", posting.userId())
                .param("type", posting.type().name())
                .param("relatedId", posting.relatedTransactionId(), java.sql.Types.BIGINT)
                .query(Long.class).single();
        // 明細の ID 順が消費順になる。返還はこの順序を逆にたどる（設計資料 8章）
        for (Entry entry : posting.entries()) {
            jdbc.sql("INSERT INTO entries (transaction_id, lot_id, account, amount) VALUES (?, ?, ?, ?)")
                    .params(transactionId, entry.lotId(), entry.account().name(), entry.amount())
                    .update();
        }
        return transactionId;
    }

    @Override
    public Optional<TransactionRecord> findTransaction(long transactionId, TransactionType type) {
        return jdbc.sql(SELECT_TRANSACTION + "WHERE t.id = ? AND t.type = ?")
                .params(transactionId, type.name()).query(JdbcLedgerRepository::toRecord).optional();
    }

    @Override
    public LotMovements findMovements(long transactionId) {
        return new LotMovements(jdbc.sql(
                        "SELECT lot_id, amount FROM entries WHERE transaction_id = ? AND amount > 0 ORDER BY id")
                .param(transactionId).query(JdbcLedgerRepository::toMovement).list());
    }

    @Override
    public LotMovements sumRelatedMovements(long relatedTransactionId, TransactionType type) {
        return new LotMovements(jdbc.sql("""
                        SELECT e.lot_id, sum(e.amount) AS amount
                          FROM transactions t JOIN entries e ON e.transaction_id = t.id
                         WHERE t.related_transaction_id = ? AND t.type = ? AND e.amount > 0
                         GROUP BY e.lot_id
                        """)
                .params(relatedTransactionId, type.name()).query(JdbcLedgerRepository::toMovement).list());
    }

    @Override
    public Points sumUsed(long lotId) {
        return new Points(jdbc.sql("""
                        SELECT coalesce(sum(amount), 0) FROM entries
                         WHERE lot_id = ? AND account IN ('RESERVED', 'REDEEMED')
                        """)
                .param(lotId).query(Long.class).single());
    }

    @Override
    public List<TransactionRecord> findHistory(String userId, Long beforeId, int limit) {
        return jdbc.sql(SELECT_TRANSACTION + "WHERE t.user_id = ? AND t.id < ? ORDER BY t.id DESC LIMIT ?")
                .params(userId, beforeId == null ? Long.MAX_VALUE : beforeId, limit)
                .query(JdbcLedgerRepository::toRecord).list();
    }

    private static LotMovement toMovement(ResultSet rs, int rowNum) throws SQLException {
        return new LotMovement(rs.getLong("lot_id"), new Points(rs.getLong("amount")));
    }

    private static TransactionRecord toRecord(ResultSet rs, int rowNum) throws SQLException {
        return new TransactionRecord(
                rs.getLong("id"),
                rs.getString("user_id"),
                TransactionType.valueOf(rs.getString("type")),
                new Points(rs.getLong("amount")),
                rs.getObject("related_transaction_id", Long.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
