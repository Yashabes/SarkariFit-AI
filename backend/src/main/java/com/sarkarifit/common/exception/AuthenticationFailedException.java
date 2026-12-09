package com.sarkarifit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when authentication credentials or session tokens are invalid or expired.
 */
public class AuthenticationFailedException extends SarkariFitException {

    public AuthenticationFailedException(String message) {
        super(HttpStatus.UNAUTHORIZED, ApiErrorCode.UNAUTHORIZED, message);
    }
}
