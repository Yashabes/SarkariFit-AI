package com.sarkarifit.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenHashServiceUnitTest {

    private final TokenHashService tokenHashService = new TokenHashService();

    @Test
    void generatesRandomTokensAndDeterministicSha256HexDigests() {
        String token1 = tokenHashService.generateRawToken();
        String token2 = tokenHashService.generateRawToken();

        assertThat(token1).isNotBlank().isNotEqualTo(token2);
        assertThat(token1).doesNotContain("+", "/", "=");

        String hash1 = tokenHashService.sha256Hex(token1);
        String hash1Again = tokenHashService.sha256Hex(token1);
        String hash2 = tokenHashService.sha256Hex(token2);

        assertThat(hash1).hasSize(64).isEqualTo(hash1Again).isNotEqualTo(hash2).isNotEqualTo(token1);
    }
}
