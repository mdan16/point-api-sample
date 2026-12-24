package com.example.point.controller;

import com.example.point.service.Refund;
import com.example.point.service.RefundService;
import com.example.point.service.domain.Points;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 利用の返還（設計資料 8章、11章）。 */
@RestController
class RefundController {

    private final RefundService refundService;
    private final IdempotentResponder responder;

    RefundController(RefundService refundService, IdempotentResponder responder) {
        this.refundService = refundService;
        this.responder = responder;
    }

    /** @param transactionId 確定（capture）のレスポンスで返した取引 ID */
    @PostMapping("/v1/transactions/{transactionId}/refunds")
    ResponseEntity<String> refund(
            @PathVariable long transactionId, @Valid @RequestBody RefundRequest body, HttpServletRequest http) {
        return responder.respond(http, body, HttpStatus.CREATED, () ->
                RefundResponse.from(refundService.refund(transactionId, new Points(body.amount()))));
    }

    record RefundRequest(@NotNull @Positive Long amount) {}

    record RefundResponse(long transactionId, long captureTransactionId, long amount) {
        static RefundResponse from(Refund refund) {
            return new RefundResponse(refund.transactionId(), refund.captureTransactionId(), refund.amount().value());
        }
    }
}
