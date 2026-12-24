package com.example.point.controller;

import com.example.point.service.WalletQueryService;
import com.example.point.service.WalletQueryService.HistoryPage;
import com.example.point.service.domain.Balance;
import com.example.point.service.domain.TransactionRecord;
import com.example.point.service.domain.TransactionType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 残高と履歴の照会（設計資料 11章）。 */
@RestController
class WalletController {

    private final WalletQueryService walletQueryService;

    WalletController(WalletQueryService walletQueryService) {
        this.walletQueryService = walletQueryService;
    }

    @GetMapping("/v1/users/{userId}/balance")
    BalanceResponse balance(@PathVariable String userId) {
        return BalanceResponse.from(walletQueryService.balance(userId));
    }

    @GetMapping("/v1/users/{userId}/transactions")
    HistoryResponse transactions(
            @PathVariable String userId,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return HistoryResponse.from(walletQueryService.history(userId, cursor, limit));
    }

    record BalanceResponse(long available, long reserved, List<Expiring> expiring) {

        record Expiring(long amount, Instant expiresAt) {}

        static BalanceResponse from(Balance balance) {
            return new BalanceResponse(
                    balance.available().value(),
                    balance.reserved().value(),
                    balance.expiring().stream().map(e -> new Expiring(e.amount().value(), e.expiresAt())).toList());
        }
    }

    record HistoryResponse(List<Item> transactions, Long nextCursor) {

        record Item(long id, TransactionType type, long amount, Long relatedTransactionId, Instant createdAt) {
            static Item from(TransactionRecord t) {
                return new Item(t.id(), t.type(), t.amount().value(), t.relatedTransactionId(), t.createdAt());
            }
        }

        static HistoryResponse from(HistoryPage page) {
            return new HistoryResponse(page.transactions().stream().map(Item::from).toList(), page.nextCursor());
        }
    }
}
