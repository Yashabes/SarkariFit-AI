package com.sarkarifit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an operation conflicts with existing unique state.
 */
public class ConflictException extends SarkariFitException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, ApiErrorCode.CONFLICT, message);
    }
}
