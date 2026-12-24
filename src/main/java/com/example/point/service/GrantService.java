package com.example.point.service;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.ExpiryPolicy;
import com.example.point.service.domain.Lot;
import com.example.point.service.domain.LotMovement;
import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.NewLot;
import com.example.point.service.domain.PointException;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LedgerRepository;
import com.example.point.service.repository.LotRepository;
import com.example.point.service.repository.WalletRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ポイントの付与と、その取り消し。
 *
 * <p>「何ポイント付けるか」は決めない。還元率や上限は変わりやすいため、キャンペーン側の責務とする（設計資料 1章）。
 */
@Service
public class GrantService {

    private final WalletRepository walletRepository;
    private final LotRepository lotRepository;
    private final LedgerRepository ledgerRepository;
    private final Ledger ledger;
    private final ExpiryPolicy expiryPolicy;
    private final Clock clock;

    GrantService(
            WalletRepository walletRepository,
            LotRepository lotRepository,
            LedgerRepository ledgerRepository,
            Ledger ledger,
            ExpiryPolicy expiryPolicy,
            Clock clock) {
        this.walletRepository = walletRepository;
        this.lotRepository = lotRepository;
        this.ledgerRepository = ledgerRepository;
        this.ledger = ledger;
        this.expiryPolicy = expiryPolicy;
        this.clock = clock;
    }

    /** 付与ごとにロットを 1 つ作る。同じ付与元・同じ内容の依頼には、最初の付与を返す（設計資料 6章）。 */
    @Transactional
    public Lot grant(GrantCommand command) {
        walletRepository.lock(command.userId());

        Instant expiresAt = expiryPolicy.expiresAt(command.lastValidDate(), clock.instant());
        return lotRepository
                .createIfAbsent(new NewLot(command.userId(), command.amount(), expiresAt, command.source()))
                .map(this::postGrant)
                .orElseGet(() -> existingGrant(command, expiresAt));
    }

    /**
     * 付与を取り消す。使われた分があれば残っている分だけ取り消し、不足額を返す（設計資料 8章）。
     *
     * <p>予約中の分も不足額に含む。その予約が後で解放されたら、もう一度取り消せば回収できる。
     */
    @Transactional
    public GrantCancellation cancel(long grantId) {
        walletRepository.lock(findLot(grantId).userId());
        Lot lot = findLot(grantId); // 残りはロックを取った後に読む（設計資料 6.2）

        if (!lot.available().isZero()) {
            ledger.post(Posting.of(
                    TransactionType.GRANT_CANCEL,
                    lot.userId(),
                    LotMovements.of(new LotMovement(lot.id(), lot.available()))));
        }
        return new GrantCancellation(grantId, lot.available(), ledgerRepository.sumUsed(grantId));
    }

    private Lot findLot(long grantId) {
        return lotRepository.findById(grantId)
                .orElseThrow(() -> new PointException(ErrorCode.GRANT_NOT_FOUND, "付与が見つかりません"));
    }

    private Lot postGrant(Lot lot) {
        ledger.post(Posting.of(
                TransactionType.GRANT, lot.userId(), LotMovements.of(new LotMovement(lot.id(), lot.granted()))));
        return lot;
    }

    private Lot existingGrant(GrantCommand command, Instant expiresAt) {
        Lot existing = lotRepository.findBySource(command.source()).orElseThrow();
        // 期限の省略時は受付時刻で値が変わるため、再送を別の内容と誤認しないよう比較しない
        boolean sameExpiry = command.lastValidDate() == null || existing.expiresAt().equals(expiresAt);
        if (!existing.userId().equals(command.userId())
                || !existing.granted().equals(command.amount())
                || !sameExpiry) {
            throw new PointException(ErrorCode.GRANT_SOURCE_CONFLICT, "同じ付与元に、異なる内容の付与があります");
        }
        return existing;
    }
}
