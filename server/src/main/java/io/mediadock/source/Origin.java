package io.mediadock.source;

import io.mediadock.Settings;
import io.mediadock.error.Failure;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import static io.mediadock.error.Failure.Code.*;

public record Origin(URI uri, String key) {
    public static Origin decode(String encoded, java.util.Set<String> hosts) {
        try {
            return parse(new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8), hosts);
        } catch (IllegalArgumentException ex) {
            throw new Failure(INVALID);
        }
    }

    public static Origin parse(String url, Settings settings) {
        return parse(url, settings.hosts());
    }

    public static Origin parse(String url, java.util.Set<String> hosts) {
        if (url == null || url.length() > 5000) throw new Failure(INVALID);
        try {
            URI uri = URI.create(url.split("#", -1)[0]);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || !uri.getHost().matches("[a-zA-Z0-9.-]*[a-zA-Z]")
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)
                    || hosts != null && !hosts.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
                throw new Failure(DENIED);
            }
            String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
            URI normalized = URI.create("https://" + uri.getHost().toLowerCase(Locale.ROOT) + path + query);
            var bytes = normalized.toASCIIString().getBytes(StandardCharsets.UTF_8);
            return new Origin(normalized, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        } catch (IllegalArgumentException ex) {
            throw new Failure(INVALID);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
