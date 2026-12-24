package com.example.point.controller;

import com.example.point.service.Capture;
import com.example.point.service.ReservationService;
import com.example.point.service.domain.Points;
import com.example.point.service.domain.Reservation;
import com.example.point.service.domain.ReservationStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 予約・確定・解放（設計資料 5.2、11章）。 */
@RestController
class ReservationController {

    private final ReservationService reservationService;
    private final IdempotentResponder responder;

    ReservationController(ReservationService reservationService, IdempotentResponder responder) {
        this.reservationService = reservationService;
        this.responder = responder;
    }

    @PostMapping("/v1/users/{userId}/reservations")
    ResponseEntity<String> reserve(
            @PathVariable String userId, @Valid @RequestBody ReserveRequest body, HttpServletRequest http) {
        return responder.respond(http, body, HttpStatus.CREATED, () ->
                ReservationResponse.from(reservationService.reserve(userId, new Points(body.amount()))));
    }

    @PostMapping("/v1/reservations/{reservationId}/capture")
    ResponseEntity<String> capture(
            @PathVariable UUID reservationId,
            @Valid @RequestBody(required = false) CaptureRequest body,
            HttpServletRequest http) {
        Points amount = body == null || body.amount() == null ? null : new Points(body.amount());
        return responder.respond(http, body, HttpStatus.OK, () ->
                CaptureResponse.from(reservationService.capture(reservationId, amount)));
    }

    @PostMapping("/v1/reservations/{reservationId}/release")
    ResponseEntity<String> release(@PathVariable UUID reservationId, HttpServletRequest http) {
        return responder.respond(http, null, HttpStatus.OK, () ->
                ReservationResponse.from(reservationService.release(reservationId)));
    }

    record ReserveRequest(@NotNull @Positive Long amount) {}

    /** @param amount 確定する額。省略すると予約の全額 */
    record CaptureRequest(@Positive Long amount) {}

    record ReservationResponse(UUID reservationId, long amount, ReservationStatus status, Instant expiresAt) {
        static ReservationResponse from(Reservation reservation) {
            return new ReservationResponse(
                    reservation.id(), reservation.amount().value(), reservation.status(), reservation.expiresAt());
        }
    }

    record CaptureResponse(long transactionId, UUID reservationId, long captured, long released) {
        static CaptureResponse from(Capture capture) {
            return new CaptureResponse(
                    capture.transactionId(),
                    capture.reservationId(),
                    capture.captured().value(),
                    capture.released().value());
        }
    }
}
