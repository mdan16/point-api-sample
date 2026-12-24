package com.example.point.infrastructure;

import com.example.point.service.domain.Points;
import com.example.point.service.domain.Reservation;
import com.example.point.service.domain.ReservationStatus;
import com.example.point.service.repository.ReservationRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReservationRepository implements ReservationRepository {

    private final JdbcClient jdbc;

    JdbcReservationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(Reservation reservation) {
        jdbc.sql("""
                        INSERT INTO reservations (id, user_id, reserve_transaction_id, amount, status, expires_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)
                .params(
                        reservation.id(),
                        reservation.userId(),
                        reservation.reserveTransactionId(),
                        reservation.amount().value(),
                        reservation.status().name(),
                        reservation.expiresAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    @Override
    public Optional<Reservation> findById(UUID id) {
        return jdbc.sql("""
                        SELECT id, user_id, reserve_transaction_id, amount, status, expires_at
                          FROM reservations WHERE id = ?
                        """)
                .param(id).query(JdbcReservationRepository::toReservation).optional();
    }

    @Override
    public void updateStatus(Reservation reservation) {
        jdbc.sql("UPDATE reservations SET status = ? WHERE id = ?")
                .params(reservation.status().name(), reservation.id()).update();
    }

    @Override
    public List<UUID> findTimedOut(Instant now, int limit) {
        return jdbc.sql("""
                        SELECT id FROM reservations
                         WHERE status = 'ACTIVE' AND expires_at <= ? ORDER BY expires_at LIMIT ?
                        """)
                .params(now.atOffset(ZoneOffset.UTC), limit).query(UUID.class).list();
    }

    private static Reservation toReservation(ResultSet rs, int rowNum) throws SQLException {
        return new Reservation(
                rs.getObject("id", UUID.class),
                rs.getString("user_id"),
                rs.getLong("reserve_transaction_id"),
                new Points(rs.getLong("amount")),
                ReservationStatus.valueOf(rs.getString("status")),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant());
    }
}
