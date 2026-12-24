package com.example.point.service.domain;

/** 業務規則に反する要求。投げられると DB トランザクションはロールバックされ、何も記帳されない。 */
public class PointException extends RuntimeException {

    private final ErrorCode code;

    public PointException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
