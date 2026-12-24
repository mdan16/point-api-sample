package com.example.point.infrastructure;

import com.example.point.service.repository.WalletRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWalletRepository implements WalletRepository {

    private final JdbcClient jdbc;

    JdbcWalletRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void lock(String userId) {
        jdbc.sql("INSERT INTO wallets (user_id) VALUES (?) ON CONFLICT DO NOTHING").param(userId).update();
        jdbc.sql("SELECT user_id FROM wallets WHERE user_id = ? FOR UPDATE").param(userId).query(String.class).single();
    }
}
