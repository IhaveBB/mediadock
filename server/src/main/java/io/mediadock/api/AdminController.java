package io.mediadock.api;

import io.mediadock.Settings;
import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import io.mediadock.source.Origin;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.context.MessageSource;
import org.springframework.web.bind.annotation.*;
import static io.mediadock.error.Failure.Code.*;

@RestController
@RequestMapping("/admin")
public class AdminController {
    private final Settings settings;
    private final MediaCache cache;
    private final MessageSource messages;

    public AdminController(Settings settings, MediaCache cache, MessageSource messages) {
        this.settings = settings;
        this.cache = cache;
        this.messages = messages;
    }

    private void authorize(String authorization) {
        if (settings.token().isBlank() || !MessageDigest.isEqual(
                ("Bearer " + settings.token()).getBytes(StandardCharsets.UTF_8),
                authorization.getBytes(StandardCharsets.UTF_8))) throw new Failure(UNAUTHORIZED);
    }

    @GetMapping("/stats")
    Map<String, Long> stats(@RequestHeader(defaultValue = "") String authorization) {
        authorize(authorization);
        return cache.stats();
    }

    record Result(String url, String code, String message) {}

    @PostMapping("/{action:warmup|evict}")
    List<Result> operate(@PathVariable String action, @RequestHeader(defaultValue = "") String authorization,
                         @RequestBody List<String> urls, Locale locale) {
        authorize(authorization);
        if (urls.isEmpty() || urls.size() > 100) throw new Failure(INVALID);
        return urls.stream().distinct().map(url -> {
            try {
                var origin = Origin.parse(url, settings);
                if (action.equals("warmup")) cache.original(origin);
                else cache.evict(origin);
                return new Result(url, "OK", null);
            } catch (Failure ex) {
                return new Result(url, ex.code.name(), messages.getMessage(ex.code.name(), null, locale));
            }
        }).toList();
    }
}
