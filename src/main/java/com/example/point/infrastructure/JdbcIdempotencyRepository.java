package com.example.point.infrastructure;

import com.example.point.service.IdempotentRequest;
import com.example.point.service.StoredResponse;
import com.example.point.service.repository.IdempotencyRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIdempotencyRepository implements IdempotencyRepository {

    private final JdbcClient jdbc;

    JdbcIdempotencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean tryStart(IdempotentRequest request, Instant now) {
        return jdbc.sql("""
                        INSERT INTO idempotency_keys (client_id, key, request_hash, created_at)
                        VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                        """)
                .params(request.clientId(), request.key(), request.requestHash(), now.atOffset(ZoneOffset.UTC))
                .update() == 1;
    }

    @Override
    public void saveResponse(IdempotentRequest request, StoredResponse response) {
        jdbc.sql("""
                        UPDATE idempotency_keys SET response_status = ?, response_body = ?::jsonb
                         WHERE client_id = ? AND key = ?
                        """)
                .params(response.status(), response.body(), request.clientId(), request.key())
                .update();
    }

    @Override
    public Optional<Recorded> find(String clientId, String key) {
        return jdbc.sql("""
                        SELECT request_hash, response_status, response_body
                          FROM idempotency_keys WHERE client_id = ? AND key = ?
                        """)
                .params(clientId, key)
                .query((rs, rowNum) -> new Recorded(
                        rs.getString("request_hash"),
                        new StoredResponse(rs.getInt("response_status"), rs.getString("response_body"))))
                .optional();
    }

    @Override
    public int deleteOlderThan(Instant threshold) {
        return jdbc.sql("DELETE FROM idempotency_keys WHERE created_at < ?")
                .param(threshold.atOffset(ZoneOffset.UTC)).update();
    }
}
