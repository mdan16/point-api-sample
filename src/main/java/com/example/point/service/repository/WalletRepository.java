package com.example.point.service.repository;

/** ウォレット。残高は持たず、ロックの単位としてだけ使う（設計資料 4章、6.2）。 */
public interface WalletRepository {

    /**
     * ウォレットの行ロックを取る。なければ作る。ロックは DB トランザクションの終わりまで続く。
     *
     * <p>残高や予約は、必ずこの呼び出しの<b>後に</b>読むこと。先に読んだ値で判定すると二重利用になる。
     */
    void lock(String userId);
}
