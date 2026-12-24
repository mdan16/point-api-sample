package com.example.point.service;

import com.example.point.service.domain.Balance;
import com.example.point.service.domain.TransactionRecord;
import com.example.point.service.repository.LedgerRepository;
import com.example.point.service.repository.LotRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 残高と履歴の照会。ロックは取らない。 */
@Service
@Transactional(readOnly = true)
public class WalletQueryService {

    private final LotRepository lotRepository;
    private final LedgerRepository ledgerRepository;
    private final Clock clock;

    WalletQueryService(LotRepository lotRepository, LedgerRepository ledgerRepository, Clock clock) {
        this.lotRepository = lotRepository;
        this.ledgerRepository = ledgerRepository;
        this.clock = clock;
    }

    public Balance balance(String userId) {
        return Balance.of(lotRepository.findRemaining(userId), clock.instant());
    }

    /** @param cursor 前ページの nextCursor。最初のページは null */
    public HistoryPage history(String userId, Long cursor, int limit) {
        // 1 件多く読んで、次のページの有無を判定する
        List<TransactionRecord> found = ledgerRepository.findHistory(userId, cursor, limit + 1);
        if (found.size() <= limit) {
            return new HistoryPage(found, null);
        }
        List<TransactionRecord> page = found.subList(0, limit);
        return new HistoryPage(page, page.getLast().id());
    }

    /** @param nextCursor 続きがなければ null */
    public record HistoryPage(List<TransactionRecord> transactions, Long nextCursor) {}
}
