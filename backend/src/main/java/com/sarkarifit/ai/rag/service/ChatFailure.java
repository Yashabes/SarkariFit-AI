package com.sarkarifit.ai.rag.service;

import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.SarkariFitException;
import org.springframework.http.HttpStatus;

final class ChatFailure extends SarkariFitException {

    private ChatFailure(HttpStatus status, ApiErrorCode code, String message) {
        super(status, code, message);
    }

    static ChatFailure unavailable(String message) {
        return new ChatFailure(HttpStatus.SERVICE_UNAVAILABLE, ApiErrorCode.SERVICE_UNAVAILABLE, message);
    }

    static ChatFailure rateLimit() {
        return new ChatFailure(HttpStatus.TOO_MANY_REQUESTS, ApiErrorCode.RATE_LIMIT_EXCEEDED,
                "Too many chat requests. Try again in the next minute.");
    }
}
