package com.example.point.service;

import com.example.point.service.domain.Posting;
import com.example.point.service.repository.LedgerRepository;
import com.example.point.service.repository.LotRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 記帳の唯一の入口。台帳への追記とキャッシュの更新を、必ず組で行う（設計資料 4章）。
 *
 * <p>MANDATORY なので、ウォレットのロックを含む呼び出し元の DB トランザクションなしでは記帳できない。
 */
@Component
public class Ledger {

    private final LedgerRepository ledgerRepository;
    private final LotRepository lotRepository;

    Ledger(LedgerRepository ledgerRepository, LotRepository lotRepository) {
        this.ledgerRepository = ledgerRepository;
        this.lotRepository = lotRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long post(Posting posting) {
        long transactionId = ledgerRepository.append(posting);
        lotRepository.applyToCache(posting);
        return transactionId;
    }
}
