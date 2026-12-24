package com.example.point.service;

import com.example.point.service.domain.LotMovement;
import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LotRepository;
import com.example.point.service.repository.WalletRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 1 ユーザー分の失効を記帳する（設計資料 7章）。
 *
 * <p>期限切れのポイントは記帳の前から使えない。ここで行うのは、履歴と会計のための記録である。
 */
@Service
public class LotExpirationService {

    private final WalletRepository walletRepository;
    private final LotRepository lotRepository;
    private final Ledger ledger;
    private final Clock clock;

    LotExpirationService(
            WalletRepository walletRepository, LotRepository lotRepository, Ledger ledger, Clock clock) {
        this.walletRepository = walletRepository;
        this.lotRepository = lotRepository;
        this.ledger = ledger;
        this.clock = clock;
    }

    /** 残りのあるロットだけが対象なので、何度実行しても二重に失効しない。 */
    @Transactional
    public void expire(String userId) {
        walletRepository.lock(userId);

        Instant now = clock.instant();
        LotMovements expired = new LotMovements(lotRepository.findRemaining(userId).stream()
                .filter(lot -> lot.isExpiredAt(now) && !lot.available().isZero())
                .map(lot -> new LotMovement(lot.id(), lot.available()))
                .toList());
        if (!expired.isEmpty()) {
            ledger.post(Posting.of(TransactionType.EXPIRE, userId, expired));
        }
    }
}
