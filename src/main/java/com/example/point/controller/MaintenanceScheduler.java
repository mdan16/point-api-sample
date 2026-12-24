package com.example.point.controller;

import com.example.point.service.ExpirationBatchService;
import com.example.point.service.IdempotencyService;
import com.example.point.service.IntegrityCheckService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 時刻を起点にした入口。HTTP の Controller と同じく、Service を呼ぶだけにする。
 *
 * <p>各処理は再実行できるので、複数台で同時に動いても結果は変わらない（設計資料 7章）。
 */
@Component
@EnableScheduling
@ConditionalOnBooleanProperty("point.scheduling.enabled")
class MaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceScheduler.class);

    private final ExpirationBatchService expirationBatchService;
    private final IdempotencyService idempotencyService;
    private final IntegrityCheckService integrityCheckService;

    MaintenanceScheduler(
            ExpirationBatchService expirationBatchService,
            IdempotencyService idempotencyService,
            IntegrityCheckService integrityCheckService) {
        this.expirationBatchService = expirationBatchService;
        this.idempotencyService = idempotencyService;
        this.integrityCheckService = integrityCheckService;
    }

    /** 予約の期限切れと失効（設計資料 5.2、7章）。 */
    @Scheduled(fixedDelayString = "${point.scheduling.expiration-interval}")
    void expire() {
        expirationBatchService.run();
        idempotencyService.purgeExpiredKeys();
    }

    /** 日次の整合性検査（設計資料 9章）。検出したら人が原因を調べる。 */
    @Scheduled(cron = "${point.scheduling.integrity-check-cron}", zone = "${point.zone}")
    void checkIntegrity() {
        List<String> violations = integrityCheckService.check().violations();
        if (!violations.isEmpty()) {
            log.error("台帳の不整合を {} 件検出しました: {}", violations.size(), violations);
        }
    }
}
