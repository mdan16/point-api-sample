package com.example.point.service.domain;

/** ポイントの置き場所。残高はこの勘定ごとの明細の合計から導く（設計資料 3章）。 */
public enum Account {
    /** 発行元。常に 0 以下になり、絶対値が純発行額を表す。 */
    ISSUED,
    /** ユーザーの持ち分: 利用可能。 */
    AVAILABLE,
    /** ユーザーの持ち分: 予約中。 */
    RESERVED,
    /** 利用済み。 */
    REDEEMED,
    /** 失効済み。 */
    EXPIRED
}
