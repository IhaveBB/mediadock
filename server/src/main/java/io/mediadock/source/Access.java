package io.mediadock.source;

import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import static io.mediadock.error.Failure.Code.*;

@Component
public class Access {
    public enum Mode { ALLOWLIST, SIGNED, PUBLIC }
    private final Mode mode;
    private final byte[] key;
    private final MediaCache cache;

    public Access(MediaCache cache, @Value("${MEDIA_MODE:ALLOWLIST}") Mode mode,
                  @Value("${MEDIA_SIGNING_KEY:}") String secret) {
        this.mode = mode;
        this.cache = cache;
        key = secret.getBytes(StandardCharsets.UTF_8);
        if (mode == Mode.SIGNED && key.length < 32) throw new IllegalArgumentException("MEDIA_SIGNING_KEY");
    }

    public Mode mode() {
        return mode;
    }

    private Set<String> hosts() {
        return mode == Mode.ALLOWLIST ? cache.policy().hosts() : null;
    }

    public boolean allowed(String url) {
        return mode != Mode.ALLOWLIST || cache.policy().hosts().contains(java.net.URI.create(url).getHost());
    }

    public Origin admin(String url) {
        return Origin.parse(url, hosts());
    }

    public Origin resolve(String source, HttpServletRequest request) {
        if (mode == Mode.SIGNED) {
            String query = request.getQueryString();
            String signature = request.getParameter("sig");
            String expires = request.getParameter("exp");
            if (query == null || signature == null || expires == null || !expires.matches("[0-9]{1,12}")
                    || Long.parseLong(expires) <= Instant.now().getEpochSecond()
                    || !signature.matches("[0-9a-f]{64}") || !query.endsWith("&sig=" + signature)
                    || request.getParameterMap().values().stream().anyMatch(v -> v.length != 1)) {
                throw new Failure(DENIED);
            }
            String payload = request.getRequestURI() + "?" + query.substring(0, query.lastIndexOf("&sig="));
            if (!MessageDigest.isEqual(sign(payload), HexFormat.of().parseHex(signature))) throw new Failure(DENIED);
        }
        return Origin.decode(source, hosts());
    }

    public String link(String url, boolean play) {
        String source = Base64.getUrlEncoder().withoutPadding().encodeToString(
                admin(url).uri().toASCIIString().getBytes(StandardCharsets.UTF_8));
        String path = play ? "/v1/motion/" + source + "?compatible=true" : "/v1/file/" + source;
        if (mode != Mode.SIGNED) return path;
        String payload = path + (play ? "&exp=" : "?exp=") + (Instant.now().getEpochSecond() + 600);
        return payload + "&sig=" + HexFormat.of().formatHex(sign(payload));
    }

    private byte[] sign(String payload) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
