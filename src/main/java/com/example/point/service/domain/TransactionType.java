package com.example.point.service.domain;

/**
 * 取引の種類。設計資料 3章の図の矢印と 1 対 1 で対応する。
 *
 * <p>移動の向きはここだけで定義する。呼び出し側が符号を扱わないので、向きの取り違えが起きない。
 */
public enum TransactionType {
    GRANT(Account.ISSUED, Account.AVAILABLE),
    GRANT_CANCEL(Account.AVAILABLE, Account.ISSUED),
    RESERVE(Account.AVAILABLE, Account.RESERVED),
    CAPTURE(Account.RESERVED, Account.REDEEMED),
    RELEASE(Account.RESERVED, Account.AVAILABLE),
    REFUND(Account.REDEEMED, Account.AVAILABLE),
    EXPIRE(Account.AVAILABLE, Account.EXPIRED);

    private final Account from;
    private final Account to;

    TransactionType(Account from, Account to) {
        this.from = from;
        this.to = to;
    }

    public Account from() {
        return from;
    }

    public Account to() {
        return to;
    }
}
