package io.mediadock.api;

import io.mediadock.Settings;
import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import io.mediadock.source.Access;
import io.mediadock.cache.Policy;
import java.io.IOException;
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

    private final Access access;
    private final Traffic traffic;
    private final Warmups warmups;

    public AdminController(Settings settings, MediaCache cache, MessageSource messages, Access access,
                           Traffic traffic, Warmups warmups) {
        this.access = access;
        this.traffic = traffic;
        this.warmups = warmups;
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
    Map<String, Long> stats(@RequestHeader(defaultValue = "") String authorization) throws IOException {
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
                var origin = access.admin(url);
                if (action.equals("warmup")) cache.inspect(origin);
                else cache.evict(origin);
                return new Result(url, "OK", null);
            } catch (Failure ex) {
                return new Result(url, ex.code.name(), messages.getMessage(ex.code.name(), null, locale));
            }
        }).toList();
    }

    @GetMapping("/dashboard")
    Map<String, Object> dashboard(@RequestHeader(defaultValue = "") String authorization) throws IOException {
        authorize(authorization);
        return Map.of("stats", cache.stats(), "traffic", traffic.snapshot(), "jobs", warmups.jobs(),
                "resources", cache.resources(), "policy", cache.policy(), "mode", access.mode());
    }

    @PostMapping("/jobs")
    UUID start(@RequestHeader(defaultValue = "") String authorization, @RequestBody List<String> urls) {
        authorize(authorization);
        return warmups.submit(urls);
    }

    @PostMapping("/policy")
    Policy configure(@RequestHeader(defaultValue = "") String authorization, @RequestBody Policy policy) throws IOException {
        authorize(authorization);
        cache.configure(policy);
        return cache.policy();
    }

    @PostMapping("/link")
    Map<String, String> link(@RequestHeader(defaultValue = "") String authorization, @RequestBody Map<String, String> body) {
        authorize(authorization);
        return Map.of("url", access.link(body.get("url"), "play".equals(body.get("kind"))));
    }

    @PostMapping("/entries/{key}/{action:verify|delete|prune}")
    boolean manage(@RequestHeader(defaultValue = "") String authorization, @PathVariable String key,
                   @PathVariable String action) {
        authorize(authorization);
        if (action.equals("verify")) return cache.verify(key);
        cache.remove(key, action.equals("prune"));
        return true;
    }
}
