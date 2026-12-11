package com.sarkarifit.discovery.net;

public final class DiscoveryFailure extends RuntimeException {
    private final int retrySeconds;

    public DiscoveryFailure(String code) {
        this(code, 0);
    }

    DiscoveryFailure(String code, int retrySeconds) {
        super(code);
        this.retrySeconds = retrySeconds;
    }

    public int retrySeconds() {
        return retrySeconds;
    }
}
