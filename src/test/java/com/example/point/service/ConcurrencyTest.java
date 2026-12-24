package com.example.point.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.point.service.domain.*;
import com.example.point.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("6章 二重処理を防ぐ（並列実行）")
class ConcurrencyTest extends IntegrationTest {

    private static final int THREADS = 16;

    @Autowired ReservationService reservationService;
    @Autowired IdempotencyService idempotencyService;

    @Test
    @DisplayName("6.2 同じユーザーが並列に予約しても、合計は残高を超えない")
    void 同時利用() throws Exception {
        grant(60, JAN_31);
        grant(40, MAR_31);

        List<Boolean> results = runInParallel(i -> () -> {
            try {
                reservationService.reserve(USER, new Points(30));
                return true;
            } catch (PointException e) {
                assertThat(e.code()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
                return false;
            }
        });

        assertThat(results).filteredOn(succeeded -> succeeded).hasSize(3);
        assertBalance(10, 90);
    }

    @Test
    @DisplayName("6.1 同じ Idempotency-Key を並列に送っても、記帳は 1 回だけ")
    void 同時再送() throws Exception {
        StoredResponse response = new StoredResponse(201, "{\"n\": 1}");

        List<StoredResponse> results = runInParallel(i -> () ->
                idempotencyService.execute(new IdempotentRequest("client", "key", "hash"), () -> {
                    grant(100, JAN_31);
                    return response;
                }));

        assertThat(results).hasSize(THREADS).containsOnly(response);
        assertBalance(100, 0);
    }

    @Test
    @DisplayName("6章 キーが別でも、同じ付与元からは並列に 1 回しか付与しない")
    void 同時付与() throws Exception {
        GrantCommand command = new GrantCommand(USER, new Points(100), JAN_31, new GrantSource("ORDER", "o-1"));

        List<Long> ids = runInParallel(i -> () -> grantService.grant(command).id());

        assertThat(ids).containsOnly(ids.getFirst());
        assertBalance(100, 0);
    }

    @Test
    @DisplayName("5.2 確定と解放が同時に来ても、どちらか一方だけが成功する")
    void 確定と解放の競合() throws Exception {
        grant(100, JAN_31);
        Reservation reservation = reservationService.reserve(USER, new Points(100));

        List<Boolean> results = runInParallel(i -> () -> {
            try {
                if (i % 2 == 0) {
                    reservationService.capture(reservation.id(), null);
                } else {
                    reservationService.release(reservation.id());
                }
                return true;
            } catch (PointException e) {
                return false;
            }
        });

        assertThat(results).filteredOn(succeeded -> succeeded).hasSize(1);
    }

    private interface Task<T> {
        Callable<T> forThread(int index);
    }

    /** 全スレッドの開始を揃えて、競合を起こしやすくする。 */
    private static <T> List<T> runInParallel(Task<T> task) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(THREADS);
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS)) {
            List<Future<T>> futures = IntStream.range(0, THREADS).mapToObj(i -> executor.submit(() -> {
                barrier.await();
                return task.forThread(i).call();
            })).toList();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
