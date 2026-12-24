package com.example.point.service;

import com.example.point.service.repository.LotRepository;
import com.example.point.service.repository.ReservationRepository;
import java.time.Clock;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 期限切れの予約とロットをまとめて処理する（設計資料 5.2、7章）。
 *
 * <p>このクラスは DB トランザクションを張らない。1 件ごとに独立してコミットするので、
 * 途中で止まっても続きから再実行でき、1 件の失敗が他のユーザーに影響しない。
 */
@Service
public class ExpirationBatchService {

    private static final Logger log = LoggerFactory.getLogger(ExpirationBatchService.class);
    private static final int PAGE_SIZE = 500;

    private final ReservationRepository reservationRepository;
    private final LotRepository lotRepository;
    private final ReservationService reservationService;
    private final LotExpirationService lotExpirationService;
    private final Clock clock;

    ExpirationBatchService(
            ReservationRepository reservationRepository,
            LotRepository lotRepository,
            ReservationService reservationService,
            LotExpirationService lotExpirationService,
            Clock clock) {
        this.reservationRepository = reservationRepository;
        this.lotRepository = lotRepository;
        this.reservationService = reservationService;
        this.lotExpirationService = lotExpirationService;
        this.clock = clock;
    }

    /** 予約の解放を先に行う。解放で戻ったポイントのロットが期限切れなら、同じ実行で失効まで進む。 */
    public Result run() {
        int releasedReservations = processAll(
                () -> reservationRepository.findTimedOut(clock.instant(), PAGE_SIZE),
                reservationService::releaseIfTimedOut);
        int expiredUsers = processAll(
                () -> lotRepository.findUsersWithExpiredLots(clock.instant(), PAGE_SIZE),
                lotExpirationService::expire);
        return new Result(releasedReservations, expiredUsers);
    }

    /** 処理済みの対象は次の検索に現れない。1 件も進まなければ、同じ失敗を繰り返さないよう打ち切る。 */
    private <T> int processAll(Supplier<List<T>> findTargets, Consumer<T> process) {
        int total = 0;
        List<T> targets;
        int succeeded;
        do {
            targets = findTargets.get();
            succeeded = 0;
            for (T target : targets) {
                try {
                    process.accept(target);
                    succeeded++;
                } catch (RuntimeException e) {
                    log.error("期限切れの処理に失敗しました: {}", target, e);
                }
            }
            total += succeeded;
        } while (targets.size() == PAGE_SIZE && succeeded > 0);
        return total;
    }

    /**
     * @param releasedReservations 処理した予約の数
     * @param expiredUsers 失効を処理したユーザーの数
     */
    public record Result(int releasedReservations, int expiredUsers) {}
}
