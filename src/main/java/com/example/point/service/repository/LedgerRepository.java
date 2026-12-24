package com.example.point.service.repository;

import com.example.point.service.domain.LotMovements;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Posting;
import com.example.point.service.domain.TransactionRecord;
import com.example.point.service.domain.TransactionType;
import java.util.List;
import java.util.Optional;

/** 台帳の正本。追記と参照だけを持ち、変更・削除の操作は用意しない（設計資料 4章）。 */
public interface LedgerRepository {

    /** 取引と明細を追記し、取引 ID を返す。 */
    long append(Posting posting);

    Optional<TransactionRecord> findTransaction(long transactionId, TransactionType type);

    /** 取引が動かした量を、記帳した順に返す。 */
    LotMovements findMovements(long transactionId);

    /** 元取引に紐づく、指定した種類の取引が動かした量をロットごとに合計する。 */
    LotMovements sumRelatedMovements(long relatedTransactionId, TransactionType type);

    /** ロットのうち、予約中または利用済みで手元にない量。 */
    Points sumUsed(long lotId);

    /** 新しい順の履歴。beforeId より前の取引を返す。null なら先頭から。 */
    List<TransactionRecord> findHistory(String userId, Long beforeId, int limit);
}
