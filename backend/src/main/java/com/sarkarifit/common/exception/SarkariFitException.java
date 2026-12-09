package com.sarkarifit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base domain exception carrying HTTP status and machine-readable {@link ApiErrorCode}.
 */
public abstract class SarkariFitException extends RuntimeException {

    private final HttpStatus status;
    private final ApiErrorCode errorCode;

    protected SarkariFitException(HttpStatus status, ApiErrorCode errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public ApiErrorCode getErrorCode() {
        return errorCode;
    }
}
