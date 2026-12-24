package com.example.point.service.repository;

import com.example.point.service.IdempotentRequest;
import com.example.point.service.StoredResponse;
import java.time.Instant;
import java.util.Optional;

public interface IdempotencyRepository {

    /**
     * キーを登録する。登録済みなら false。
     * 同じキーを処理中の別トランザクションがあれば、その完了を待ってから判定する（設計資料 6.1）。
     */
    boolean tryStart(IdempotentRequest request, Instant now);

    void saveResponse(IdempotentRequest request, StoredResponse response);

    Optional<Recorded> find(String clientId, String key);

    int deleteOlderThan(Instant threshold);

    record Recorded(String requestHash, StoredResponse response) {}
}
