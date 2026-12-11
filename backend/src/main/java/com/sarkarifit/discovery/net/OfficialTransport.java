package com.sarkarifit.discovery.net;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;

@Component
class OfficialTransport {

    private final CloseableHttpClient client;
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("discovery-http-deadlines").factory());

    OfficialTransport() {
        var connections = PoolingHttpClientConnectionManagerBuilder.create().setDnsResolver(new PublicDns())
                .setMaxConnTotal(2).setMaxConnPerRoute(1)
                .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(5))
                        .setSocketTimeout(Timeout.ofSeconds(10)).build()).build();
        client = HttpClients.custom().setConnectionManager(connections).setUserAgent("SarkariFit-Discovery/0.12")
                .setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(3))
                        .setResponseTimeout(Timeout.ofSeconds(10)).setHardCancellationEnabled(true).build())
                .disableRedirectHandling().disableAutomaticRetries().disableCookieManagement()
                .disableAuthCaching().disableContentCompression().build();
    }

    Reply get(URI uri, String accept, int maxBytes, Validators validators) {
        var request = new HttpGet(uri);
        request.setHeader("Accept", accept);
        request.setHeader("Accept-Encoding", "identity");
        if (validators.etag() != null) {
            request.setHeader("If-None-Match", validators.etag());
        }
        if (validators.modified() != null) {
            request.setHeader("If-Modified-Since", validators.modified());
        }
        var deadline = deadlines.schedule(request::cancel, 18, TimeUnit.SECONDS);
        ClassicHttpResponse response = null;
        try {
            response = client.executeOpen(null, request, null);
            int code = response.getCode();
            byte[] body = new byte[0];
            var entity = response.getEntity();
            if (code == 200 && entity != null) {
                body = readBounded(entity.getContent(), entity.getContentLength(), maxBytes);
            }
            return new Reply(code, header(response, "Location"), header(response, "Content-Type"), body,
                    new Validators(cleanHeader(response, "ETag", 512), cleanHeader(response, "Last-Modified", 128)),
                    header(response, "Retry-After"));
        } catch (SSLException ex) {
            throw new DiscoveryFailure("TLS_VERIFICATION_FAILED");
        } catch (PublicDns.BlockedAddress ex) {
            throw new DiscoveryFailure("ADDRESS_BLOCKED");
        } catch (UnknownHostException ex) {
            throw new DiscoveryFailure("HOST_UNAVAILABLE");
        } catch (IOException ex) {
            throw new DiscoveryFailure("NETWORK_UNAVAILABLE");
        } finally {
            request.cancel();
            deadline.cancel(false);
            if (response instanceof org.apache.hc.client5.http.impl.classic.CloseableHttpResponse closeable) {
                closeable.close(CloseMode.IMMEDIATE);
            }
        }
    }

    static byte[] readBounded(InputStream input, long length, int maxBytes) throws IOException {
        if (length > maxBytes) {
            throw new DiscoveryFailure("RESPONSE_TOO_LARGE");
        }
        byte[] bytes = input.readNBytes(maxBytes + 1);
        if (bytes.length > maxBytes) {
            throw new DiscoveryFailure("RESPONSE_TOO_LARGE");
        }
        return bytes;
    }

    private static String header(ClassicHttpResponse response, String name) {
        var value = response.getFirstHeader(name);
        return value == null ? null : value.getValue();
    }

    private static String cleanHeader(ClassicHttpResponse response, String name, int size) {
        String header = header(response, name);
        return header != null && header.length() <= size && header.codePoints().noneMatch(Character::isISOControl)
                ? header : null;
    }

    @PreDestroy
    void close() {
        deadlines.shutdownNow();
        client.close(CloseMode.IMMEDIATE);
    }

    record Validators(String etag, String modified) {
        static final Validators NONE = new Validators(null, null);
    }
    record Reply(int status, String location, String contentType, byte[] body, Validators validators, String retryAfter) {}
}
