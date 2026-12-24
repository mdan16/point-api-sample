package com.example.point.controller;

import com.example.point.service.GrantCancellation;
import com.example.point.service.GrantCommand;
import com.example.point.service.GrantService;
import com.example.point.service.domain.GrantSource;
import com.example.point.service.domain.Lot;
import com.example.point.service.domain.Points;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 付与と付与取消（設計資料 8章、11章）。 */
@RestController
class GrantController {

    private final GrantService grantService;
    private final IdempotentResponder responder;

    GrantController(GrantService grantService, IdempotentResponder responder) {
        this.grantService = grantService;
        this.responder = responder;
    }

    @PostMapping("/v1/users/{userId}/grants")
    ResponseEntity<String> grant(
            @PathVariable String userId, @Valid @RequestBody GrantRequest body, HttpServletRequest http) {
        return responder.respond(http, body, HttpStatus.CREATED, () ->
                GrantResponse.from(grantService.grant(body.toCommand(userId))));
    }

    @PostMapping("/v1/grants/{grantId}/cancel")
    ResponseEntity<String> cancel(@PathVariable long grantId, HttpServletRequest http) {
        return responder.respond(http, null, HttpStatus.OK, () ->
                CancellationResponse.from(grantService.cancel(grantId)));
    }

    /** @param lastValidDate 最終有効日。省略すると既定の期限になる */
    record GrantRequest(
            @NotNull @Positive Long amount,
            LocalDate lastValidDate,
            @NotBlank String sourceType,
            @NotBlank String sourceId) {

        GrantCommand toCommand(String userId) {
            return new GrantCommand(userId, new Points(amount), lastValidDate, new GrantSource(sourceType, sourceId));
        }
    }

    record GrantResponse(long grantId, String userId, long amount, Instant expiresAt) {
        static GrantResponse from(Lot lot) {
            return new GrantResponse(lot.id(), lot.userId(), lot.granted().value(), lot.expiresAt());
        }
    }

    record CancellationResponse(long grantId, long cancelled, long shortfall) {
        static CancellationResponse from(GrantCancellation result) {
            return new CancellationResponse(result.grantId(), result.cancelled().value(), result.shortfall().value());
        }
    }
}
