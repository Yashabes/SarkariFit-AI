package com.sarkarifit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an incoming operation violates domain validation rules.
 */
public class BusinessValidationException extends SarkariFitException {

    public BusinessValidationException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, ApiErrorCode.BUSINESS_RULE_VIOLATION, message);
    }

    public BusinessValidationException(HttpStatus status, ApiErrorCode errorCode, String message) {
        super(status, errorCode, message);
    }
}
