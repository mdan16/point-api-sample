package com.example.point.service.domain;

import java.time.Instant;

/** 記帳済みの取引。amount は動かした量の合計で、向きは type が表す。 */
public record TransactionRecord(
        long id, String userId, TransactionType type, Points amount, Long relatedTransactionId, Instant createdAt) {}
