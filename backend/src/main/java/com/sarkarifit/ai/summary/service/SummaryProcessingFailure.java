package com.sarkarifit.ai.summary.service;

final class SummaryProcessingFailure extends RuntimeException {
    SummaryProcessingFailure(String code) {
        super(code);
    }
}
