package com.sarkarifit.discovery.net;

import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter;
import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter.Resource;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;

public final class OfficialUrls {

    private OfficialUrls() {}

    public static URI require(URI uri, RecruitmentSourceAdapter adapter, Resource resource) {
        String path = uri.getPath();
        String raw = uri.getRawPath();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getFragment() != null
                || path == null || path.isEmpty() || raw == null || uri.toASCIIString().length() > 2048
                || raw.toLowerCase(Locale.ROOT).matches(".*%(?:2f|5c|2e|25).*")
                || path.contains("\\") || path.contains("//") || path.codePoints().anyMatch(Character::isISOControl)
                || !uri.normalize().getRawPath().equals(raw) || !adapter.permits(uri, resource)) {
            throw new DiscoveryFailure("DESTINATION_BLOCKED");
        }
        return URI.create("https://" + uri.getHost().toLowerCase(Locale.ROOT) + raw + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
    }

    public static Optional<URI> listedPdf(URI listing, String href, RecruitmentSourceAdapter adapter) {
        if (href == null || href.isBlank()) {
            return Optional.empty();
        }
        try {
            URI resolved = listing.resolve(URI.create(href.strip().replace(" ", "%20")));
            String value = resolved.toASCIIString();
            int fragment = value.indexOf('#');
            return Optional.of(require(URI.create(fragment < 0 ? value : value.substring(0, fragment)), adapter, Resource.PDF));
        } catch (IllegalArgumentException | DiscoveryFailure ignored) {
            return Optional.empty();
        }
    }

    static URI redirect(URI original, String location, RecruitmentSourceAdapter adapter, Resource resource) {
        if (location == null || location.isBlank()) {
            throw new DiscoveryFailure("REDIRECT_INVALID");
        }
        try {
            URI target = require(original.resolve(URI.create(location)), adapter, resource);
            if (resource == Resource.ROBOTS && !original.getHost().equals(target.getHost())) {
                throw new DiscoveryFailure("ROBOTS_REDIRECT_BLOCKED");
            }
            return target;
        } catch (IllegalArgumentException ex) {
            throw new DiscoveryFailure("REDIRECT_INVALID");
        }
    }
}
