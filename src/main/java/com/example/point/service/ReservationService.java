package com.example.point.service;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.FefoAllocator;
import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.PointException;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.Reservation;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LedgerRepository;
import com.example.point.service.repository.LotRepository;
import com.example.point.service.repository.ReservationRepository;
import com.example.point.service.repository.WalletRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ポイントを使う。決済の失敗に備え、「予約 → 確定 / 解放」の 2 段階にする（設計資料 5章）。 */
@Service
public class ReservationService {

    private final WalletRepository walletRepository;
    private final LotRepository lotRepository;
    private final LedgerRepository ledgerRepository;
    private final ReservationRepository reservationRepository;
    private final Ledger ledger;
    private final FefoAllocator allocator;
    private final RetentionPolicy retentionPolicy;
    private final Clock clock;

    ReservationService(
            WalletRepository walletRepository,
            LotRepository lotRepository,
            LedgerRepository ledgerRepository,
            ReservationRepository reservationRepository,
            Ledger ledger,
            FefoAllocator allocator,
            RetentionPolicy retentionPolicy,
            Clock clock) {
        this.walletRepository = walletRepository;
        this.lotRepository = lotRepository;
        this.ledgerRepository = ledgerRepository;
        this.reservationRepository = reservationRepository;
        this.ledger = ledger;
        this.allocator = allocator;
        this.retentionPolicy = retentionPolicy;
        this.clock = clock;
    }

    @Transactional
    public Reservation reserve(String userId, Points amount) {
        walletRepository.lock(userId); // 残高はロックを取った後に読む（設計資料 6.2）

        Instant now = clock.instant();
        LotMovements allocated = allocator.allocate(lotRepository.findRemaining(userId), amount, now);
        long transactionId = ledger.post(Posting.of(TransactionType.RESERVE, userId, allocated));

        Reservation reservation =
                Reservation.start(userId, transactionId, amount, now.plus(retentionPolicy.reservationTtl()));
        reservationRepository.create(reservation);
        return reservation;
    }

    /**
     * 確定する。予約額より少なければ、残りを同じ DB トランザクションで解放する（設計資料 5.2）。
     *
     * <p>ロットの期限は確認しない。有効なうちに確保したポイントなので、予約中に期限が来ても使える。
     *
     * @param requested 確定する額。null なら全額
     */
    @Transactional
    public Capture capture(UUID reservationId, Points requested) {
        Reservation reservation = lockAndFind(reservationId);
        Points amount = requested != null ? requested : reservation.amount();
        reservationRepository.updateStatus(reservation.capture(amount, clock.instant()));

        LotMovements reserved = ledgerRepository.findMovements(reservation.reserveTransactionId());
        long transactionId = post(TransactionType.CAPTURE, reservation, reserved.take(amount));
        LotMovements remainder = reserved.drop(amount);
        if (!remainder.isEmpty()) {
            post(TransactionType.RELEASE, reservation, remainder);
        }
        return new Capture(transactionId, reservationId, amount, remainder.total());
    }

    @Transactional
    public Reservation release(UUID reservationId) {
        return release(lockAndFind(reservationId));
    }

    /**
     * 期限を過ぎた予約を解放する（設計資料 5.2「予約の期限切れ」）。
     *
     * @return 解放したら true。待っている間に確定・解放されていたら false
     */
    @Transactional
    public boolean releaseIfTimedOut(UUID reservationId) {
        Reservation reservation = lockAndFind(reservationId);
        if (!reservation.isActive() || !reservation.isTimedOutAt(clock.instant())) {
            return false;
        }
        release(reservation);
        return true;
    }

    private Reservation release(Reservation reservation) {
        Reservation released = reservation.release();
        reservationRepository.updateStatus(released);
        post(TransactionType.RELEASE, reservation,
                ledgerRepository.findMovements(reservation.reserveTransactionId()));
        return released;
    }

    /** ロック対象のユーザーを知るために一度読み、状態の判定にはロック後に読み直した値を使う。 */
    private Reservation lockAndFind(UUID reservationId) {
        walletRepository.lock(find(reservationId).userId());
        return find(reservationId);
    }

    private Reservation find(UUID reservationId) {
        return reservationRepository.findById(reservationId)
                .orElseThrow(() -> new PointException(ErrorCode.RESERVATION_NOT_FOUND, "予約が見つかりません"));
    }

    private long post(TransactionType type, Reservation reservation, LotMovements movements) {
        return ledger.post(Posting.relatedTo(
                reservation.reserveTransactionId(), type, reservation.userId(), movements));
    }
}
