package com.example.point.service.repository;

import java.util.List;

/** 設計資料 9章の検査 SQL。どれも空なら正常。 */
public interface IntegrityRepository {

    /** 検査 1: 合計が 0 でない取引の ID。 */
    List<Long> findUnbalancedTransactions();

    /** 検査 2: キャッシュが台帳と一致しないロットの ID。 */
    List<Long> findLotsOutOfSync();

    /** 検査 3: 予約中の額が、有効な予約の合計と一致しないユーザー。 */
    List<String> findUsersWithReservationMismatch();
}
