package com.example.point.service;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.PointException;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionRecord;
import com.example.point.service.domain.TransactionType;
import com.example.point.service.repository.LedgerRepository;
import com.example.point.service.repository.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 利用の返還。元の取引は変更せず、逆向きの取引を追記する（設計資料 8章「反対仕訳」）。 */
@Service
public class RefundService {

    private final WalletRepository walletRepository;
    private final LedgerRepository ledgerRepository;
    private final Ledger ledger;

    RefundService(WalletRepository walletRepository, LedgerRepository ledgerRepository, Ledger ledger) {
        this.walletRepository = walletRepository;
        this.ledgerRepository = ledgerRepository;
        this.ledger = ledger;
    }

    /**
     * 消費したロットへ、消費と逆の順に戻す。期限の遠いロットから戻るので、ユーザーに有利になる。
     *
     * <p>元のロットが期限切れでもそこへ戻す。使えないまま次の失効処理で落ちる（救済は新しい付与で行う）。
     */
    @Transactional
    public Refund refund(long captureTransactionId, Points amount) {
        TransactionRecord capture = ledgerRepository
                .findTransaction(captureTransactionId, TransactionType.CAPTURE)
                .orElseThrow(() -> new PointException(ErrorCode.CAPTURE_NOT_FOUND, "確定した取引が見つかりません"));
        walletRepository.lock(capture.userId());

        // 返還済み額は並行する返還で変わるため、ロックの後に読む
        LotMovements refundable = ledgerRepository
                .findMovements(captureTransactionId)
                .minus(ledgerRepository.sumRelatedMovements(captureTransactionId, TransactionType.REFUND));
        if (amount.isGreaterThan(refundable.total())) {
            throw new PointException(
                    ErrorCode.REFUND_EXCEEDS_CAPTURE, "返還できる額を超えています。返還可能: " + refundable.total().value());
        }
        long transactionId = ledger.post(Posting.relatedTo(
                captureTransactionId, TransactionType.REFUND, capture.userId(), refundable.reversed().take(amount)));
        return new Refund(transactionId, captureTransactionId, amount);
    }
}
