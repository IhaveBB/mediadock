package io.mediadock.cache;

import io.mediadock.error.Failure;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;

public record Policy(long capacity, long reserve, int ttlDays, int browserSeconds, Set<String> hosts) {
    private static final JsonMapper JSON = new JsonMapper();

    public Policy {
        if (capacity < 1 || reserve < 0 || ttlDays < 0 || ttlDays > 36500
                || browserSeconds < 0 || browserSeconds > 31536000 || hosts == null
                || hosts.stream().anyMatch(host -> host == null || !host.matches("[a-z0-9.-]+"))) {
            throw new Failure(Failure.Code.INVALID);
        }
        hosts = Set.copyOf(hosts);
    }

    static Policy load(Path root, Set<String> hosts) throws IOException {
        Files.createDirectories(root);
        Path path = root.resolve("policy.json");
        if (Files.isRegularFile(path)) return JSON.readValue(path.toFile(), Policy.class);
        return new Policy(10L << 30, 2L << 30, 0, 3600, hosts);
    }

    void save(Path root) throws IOException {
        Path path = root.resolve("policy.json");
        Path tmp = Files.createTempFile(root, "policy-", ".part");
        try {
            JSON.writeValue(tmp.toFile(), this);
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
