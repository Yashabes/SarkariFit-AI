package com.sarkarifit.common.exception;

/**
 * Canonical machine-readable API error codes returned in RFC 9457 Problem Details responses.
 */
public enum ApiErrorCode {
    VALIDATION_ERROR("VALIDATION_ERROR"),
    MALFORMED_REQUEST("MALFORMED_REQUEST"),
    UNAUTHORIZED("UNAUTHORIZED"),
    FORBIDDEN("FORBIDDEN"),
    RESOURCE_NOT_FOUND("RESOURCE_NOT_FOUND"),
    BUSINESS_RULE_VIOLATION("BUSINESS_RULE_VIOLATION"),
    CONFLICT("CONFLICT"),
    PAYLOAD_TOO_LARGE("PAYLOAD_TOO_LARGE"),
    RATE_LIMIT_EXCEEDED("RATE_LIMIT_EXCEEDED"),
    SERVICE_UNAVAILABLE("SERVICE_UNAVAILABLE"),
    INTERNAL_ERROR("INTERNAL_ERROR");

    private final String code;

    ApiErrorCode(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
