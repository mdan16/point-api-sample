package com.example.point.service;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.PointException;
import com.example.point.service.repository.IdempotencyRepository;
import java.time.Clock;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 同じリクエストの再送を 1 回の処理にまとめる（設計資料 6.1）。 */
@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final RetentionPolicy retentionPolicy;
    private final Clock clock;

    IdempotencyService(IdempotencyRepository repository, RetentionPolicy retentionPolicy, Clock clock) {
        this.repository = repository;
        this.retentionPolicy = retentionPolicy;
        this.clock = clock;
    }

    /**
     * キーの登録・記帳・レスポンスの保存を<b>1 つの DB トランザクション</b>で行う。
     * action が呼ぶ Service の @Transactional は、このトランザクションに参加する。
     * そのため action の中で外部 API を呼んではいけない。
     */
    @Transactional
    public StoredResponse execute(IdempotentRequest request, Supplier<StoredResponse> action) {
        if (!repository.tryStart(request, clock.instant())) {
            return replay(request);
        }
        StoredResponse response = action.get();
        repository.saveResponse(request, response);
        return response;
    }

    @Transactional
    public int purgeExpiredKeys() {
        return repository.deleteOlderThan(clock.instant().minus(retentionPolicy.idempotencyKey()));
    }

    private StoredResponse replay(IdempotentRequest request) {
        var recorded = repository.find(request.clientId(), request.key()).orElseThrow();
        if (!recorded.requestHash().equals(request.requestHash())) {
            throw new PointException(ErrorCode.IDEMPOTENCY_KEY_REUSED, "同じ Idempotency-Key が別の内容で使われています");
        }
        return recorded.response();
    }
}
