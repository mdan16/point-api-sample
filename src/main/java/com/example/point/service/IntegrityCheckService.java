package com.example.point.service;

import com.example.point.service.repository.IntegrityRepository;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 台帳が正しいことを確かめる（設計資料 9章）。
 *
 * <p>検出するだけで、自動では直さない。台帳とキャッシュのどちらが誤りかは調べないと分からないため。
 */
@Service
public class IntegrityCheckService {

    private final IntegrityRepository repository;

    IntegrityCheckService(IntegrityRepository repository) {
        this.repository = repository;
    }

    /** REPEATABLE READ で、3 つの検査が同じ時点のデータを見るようにする。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report check() {
        return new Report(Stream.of(
                        repository.findUnbalancedTransactions().stream().map(id -> "合計が 0 でない取引: " + id),
                        repository.findLotsOutOfSync().stream().map(id -> "台帳と一致しないロット: " + id),
                        repository.findUsersWithReservationMismatch().stream().map(id -> "予約と一致しないユーザー: " + id))
                .flatMap(violations -> violations)
                .toList());
    }

    public record Report(List<String> violations) {}
}
