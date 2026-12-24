package com.example.point.controller;

import com.example.point.service.domain.ErrorCode;
import com.example.point.service.domain.PointException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** 業務エラーを HTTP のエラーに変換する。HTTP ステータスの知識はここだけに置く（設計資料 11章）。 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler
    ProblemDetail handle(PointException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusOf(e.code()), e.getMessage());
        problem.setProperty("code", e.code());
        return problem;
    }

    /** default を書かない。エラーの種類を足したとき、対応を忘れるとコンパイルエラーになる。 */
    private static HttpStatus statusOf(ErrorCode code) {
        return switch (code) {
            case INVALID_EXPIRY -> HttpStatus.BAD_REQUEST;
            case GRANT_NOT_FOUND, RESERVATION_NOT_FOUND, CAPTURE_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case GRANT_SOURCE_CONFLICT,
                    RESERVATION_NOT_ACTIVE,
                    CAPTURE_EXCEEDS_RESERVATION,
                    REFUND_EXCEEDS_CAPTURE,
                    IDEMPOTENCY_KEY_REUSED -> HttpStatus.CONFLICT;
            case INSUFFICIENT_BALANCE -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    }
}
