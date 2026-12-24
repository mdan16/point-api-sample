package com.example.point.service.repository;

import com.example.point.service.domain.GrantSource;
import com.example.point.service.domain.Lot;
import com.example.point.service.domain.NewLot;
import com.example.point.service.domain.Posting;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface LotRepository {

    /** 同じ付与元のロットがすでにあれば、作らずに空を返す（設計資料 6章）。 */
    Optional<Lot> createIfAbsent(NewLot lot);

    Optional<Lot> findById(long id);

    Optional<Lot> findBySource(GrantSource source);

    /** 利用可能か予約中のポイントが残っているロット。期限切れも含む。 */
    List<Lot> findRemaining(String userId);

    /** 失効の記帳を待っているロットを持つユーザー。 */
    List<String> findUsersWithExpiredLots(Instant now, int limit);

    /** キャッシュ（available / reserved）に取引を反映する。{@code Ledger} 以外から呼ばないこと。 */
    void applyToCache(Posting posting);
}
