package com.example.point.service.repository;

import com.example.point.service.domain.Reservation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository {

    void create(Reservation reservation);

    Optional<Reservation> findById(UUID id);

    void updateStatus(Reservation reservation);

    /** 期限を過ぎても ACTIVE のままの予約（設計資料 5.2）。 */
    List<UUID> findTimedOut(Instant now, int limit);
}
