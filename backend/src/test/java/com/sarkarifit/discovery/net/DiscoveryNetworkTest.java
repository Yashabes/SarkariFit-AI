package com.sarkarifit.discovery.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter.Resource;
import com.sarkarifit.discovery.adapter.RrbChandigarhAdapter;
import com.sarkarifit.discovery.net.OfficialTransport.Reply;
import com.sarkarifit.discovery.net.OfficialTransport.Validators;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class DiscoveryNetworkTest {

    private final RrbChandigarhAdapter adapter = new RrbChandigarhAdapter();

    @Test
    void allowsOnlyFixedHttpsDestinationsAndRejectsNonPublicAddresses() throws Exception {
        for (String url : List.of("http://www.rrbcdg.gov.in/uploads/a.pdf",
                "https://www.rrbcdg.gov.in.evil.test/uploads/a.pdf", "https://127.0.0.1/uploads/a.pdf",
                "https://www.rrbcdg.gov.in:8443/uploads/a.pdf", "https://a@www.rrbcdg.gov.in/uploads/a.pdf",
                "https://www.rrbcdg.gov.in/uploads/%2E%2E/secret.pdf",
                "https://www.rrbcdg.gov.in/uploads/a.pdf?destination=internal")) {
            assertThatThrownBy(() -> OfficialUrls.require(URI.create(url), adapter, Resource.PDF))
                    .isInstanceOf(DiscoveryFailure.class).hasMessage("DESTINATION_BLOCKED");
        }
        assertThat(OfficialUrls.require(URI.create("https://www.rrbcdg.gov.in:443/uploads/a.pdf"), adapter, Resource.PDF))
                .isEqualTo(URI.create("https://www.rrbcdg.gov.in/uploads/a.pdf"));
        for (String address : List.of("127.0.0.1", "0.0.0.0", "10.1.1.1", "169.254.169.254", "192.168.1.2",
                "100.64.1.1", "192.0.2.1", "203.0.113.1", "::1", "fc00::1", "fe80::1", "::ffff:127.0.0.1")) {
            assertThat(PublicDns.isPublic(InetAddress.getByName(address))).as(address).isFalse();
        }
        assertThat(PublicDns.isPublic(InetAddress.getByName("8.8.8.8"))).isTrue();
        assertThat(PublicDns.isPublic(InetAddress.getByName("2606:4700::1111"))).isTrue();
    }

    @Test
    void enforcesRobotsPrecedenceAndEncodedPathRules() {
        var robots = RobotsPolicy.parse(bytes("""
                User-agent: *
                Allow: /
                User-agent: SarkariFit-Discovery
                Disallow: /uploads/
                Allow: /uploads/public/*.pdf$
                Disallow: /uploads/public/hidden%20file.pdf
                Crawl-delay: 2.5
                """));
        assertThat(robots.delaySeconds()).isEqualTo(3);
        assertThat(robots.permits(URI.create("https://www.rrbcdg.gov.in/uploads/public/a.pdf"))).isTrue();
        assertThat(robots.permits(URI.create("https://www.rrbcdg.gov.in/uploads/public/hidden%20file.pdf"))).isFalse();
        assertThat(robots.permits(URI.create("https://www.rrbcdg.gov.in/uploads/private/a.pdf"))).isFalse();
    }

    @Test
    void neverConnectsToBlockedRedirectTarget() {
        OfficialTransport transport = mock(OfficialTransport.class);
        URI base = adapter.listing();
        when(transport.get(eq(base.resolve("/robots.txt")), anyString(), anyInt(), any()))
                .thenReturn(new Reply(404, null, null, new byte[0], Validators.NONE, null));
        when(transport.get(eq(base), anyString(), anyInt(), any()))
                .thenReturn(new Reply(302, "https://169.254.169.254/latest/meta-data", null, new byte[0], Validators.NONE, null));
        assertThatThrownBy(() -> new DiscoveryHttp(transport).open(adapter).listing(null, null))
                .isInstanceOf(DiscoveryFailure.class).hasMessage("DESTINATION_BLOCKED");
        verify(transport, org.mockito.Mockito.times(2)).get(any(), anyString(), anyInt(), any());
    }

    @Test
    void stopsAtRobotsDenialAndRejectsMislabeledPdf() {
        OfficialTransport transport = mock(OfficialTransport.class);
        URI pdf = adapter.listing().resolve("/uploads/a.pdf");
        when(transport.get(eq(adapter.listing().resolve("/robots.txt")), anyString(), anyInt(), any()))
                .thenReturn(new Reply(200, null, "text/plain", bytes("User-agent: *\nDisallow: /uploads/"), Validators.NONE, null));
        var client = new DiscoveryHttp(transport);
        assertThatThrownBy(() -> client.open(adapter).pdf(pdf, 2048)).hasMessage("ROBOTS_DISALLOWED");
        verify(transport, org.mockito.Mockito.never()).get(eq(pdf), anyString(), anyInt(), any());
        when(transport.get(eq(adapter.listing().resolve("/robots.txt")), anyString(), anyInt(), any()))
                .thenReturn(new Reply(404, null, null, new byte[0], Validators.NONE, null));
        when(transport.get(eq(pdf), anyString(), eq(2048), any()))
                .thenReturn(new Reply(200, null, "application/pdf", bytes("<html>Access check</html>"), Validators.NONE, null));
        assertThatThrownBy(() -> client.open(adapter).pdf(pdf, 2048)).hasMessage("PDF_SIGNATURE_INVALID");
    }

    @Test
    void boundsDeclaredAndChunkedBodies() throws Exception {
        assertThatThrownBy(() -> OfficialTransport.readBounded(new ByteArrayInputStream(new byte[0]), 9, 8))
                .hasMessage("RESPONSE_TOO_LARGE");
        assertThatThrownBy(() -> OfficialTransport.readBounded(new ByteArrayInputStream(new byte[9]), -1, 8))
                .hasMessage("RESPONSE_TOO_LARGE");
        assertThat(OfficialTransport.readBounded(new ByteArrayInputStream(bytes("fixture")), -1, 8))
                .isEqualTo(bytes("fixture"));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
