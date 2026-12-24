package com.example.point.infrastructure;

import com.example.point.service.domain.Account;
import com.example.point.service.domain.GrantSource;
import com.example.point.service.domain.Lot;
import com.example.point.service.domain.LotMovement;
import com.example.point.service.domain.NewLot;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LotRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLotRepository implements LotRepository {

    private static final String COLUMNS =
            "id, user_id, granted, available, reserved, expires_at, source_type, source_id";

    private final JdbcClient jdbc;

    JdbcLotRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Lot> createIfAbsent(NewLot lot) {
        return jdbc.sql("""
                        INSERT INTO lots (user_id, granted, expires_at, source_type, source_id)
                        VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (source_type, source_id) DO NOTHING
                        RETURNING\s""" + COLUMNS)
                .params(lot.userId(), lot.granted().value(), utc(lot.expiresAt()), lot.source().type(), lot.source().id())
                .query(JdbcLotRepository::toLot)
                .optional();
    }

    @Override
    public Optional<Lot> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM lots WHERE id = ?")
                .param(id).query(JdbcLotRepository::toLot).optional();
    }

    @Override
    public Optional<Lot> findBySource(GrantSource source) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM lots WHERE source_type = ? AND source_id = ?")
                .params(source.type(), source.id()).query(JdbcLotRepository::toLot).optional();
    }

    @Override
    public List<Lot> findRemaining(String userId) {
        // 期限の判定はしない。規則は Lot.isUsableAt の 1 か所に置く
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM lots
                        WHERE user_id = ? AND (available > 0 OR reserved > 0)
                        ORDER BY expires_at, id
                        """)
                .param(userId).query(JdbcLotRepository::toLot).list();
    }

    @Override
    public List<String> findUsersWithExpiredLots(Instant now, int limit) {
        return jdbc.sql("""
                        SELECT DISTINCT user_id FROM lots
                        WHERE available > 0 AND expires_at <= ?
                        LIMIT ?
                        """)
                .params(utc(now), limit).query(String.class).list();
    }

    @Override
    public void applyToCache(Posting posting) {
        int availableSign = signOf(Account.AVAILABLE, posting.type());
        int reservedSign = signOf(Account.RESERVED, posting.type());
        for (LotMovement movement : posting.movements().values()) {
            long amount = movement.amount().value();
            jdbc.sql("UPDATE lots SET available = available + ?, reserved = reserved + ? WHERE id = ?")
                    .params(availableSign * amount, reservedSign * amount, movement.lotId())
                    .update();
        }
    }

    private static int signOf(Account account, TransactionType type) {
        if (type.from() == account) {
            return -1;
        }
        return type.to() == account ? 1 : 0;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Lot toLot(ResultSet rs, int rowNum) throws SQLException {
        return new Lot(
                rs.getLong("id"),
                rs.getString("user_id"),
                new Points(rs.getLong("granted")),
                new Points(rs.getLong("available")),
                new Points(rs.getLong("reserved")),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                new GrantSource(rs.getString("source_type"), rs.getString("source_id")));
    }
}
