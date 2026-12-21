package io.mediadock.cache;

import io.mediadock.Settings;
import io.mediadock.error.Failure;
import io.mediadock.source.Origin;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import static io.mediadock.error.Failure.Code.STORAGE;

/** Single-writer volume. Only completed cache entries participate in eviction. */
final class CacheIndex {
    record Entry(String key, String url, String type, long bytes, long derived, long accessed, String pair, boolean motion) {}
    private final Path root;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Map<String, String> pairs = new ConcurrentHashMap<>();
    private final ReentrantLock[] locks = Stream.generate(ReentrantLock::new).limit(1024).toArray(ReentrantLock[]::new);
    private final Map<String, Integer> reading = new HashMap<>();
    private long used;
    volatile Policy policy;

    synchronized void retain(String key) {
        reading.merge(key, 1, Integer::sum);
    }

    synchronized void release(String key) {
        reading.computeIfPresent(key, (ignored, count) -> count == 1 ? null : count - 1);
    }

    CacheIndex(Settings settings) {
        root = settings.root().toAbsolutePath().normalize();
        try {
            policy = Policy.load(root, settings.hosts());
            try (var paths = Files.walk(root, 4)) {
                var iterator = paths.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).iterator();
                while (iterator.hasNext()) {
                    Path file = iterator.next();
                    String key = file.getParent().getFileName().toString();
                    if (key.matches("[a-f0-9]{64}") && file.getParent().equals(dir(key))) {
                        if (file.getFileName().toString().matches("(pending|metadata)-[0-9]+[.]part")) {
                            Files.deleteIfExists(file);
                        }
                        if (file.endsWith("original")) refresh(key);
                    }
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    ReentrantLock lock(String key) {
        return locks[Math.floorMod(key.hashCode(), locks.length)];
    }

    Path dir(String key) {
        if (!key.matches("[a-f0-9]{64}")) throw new Failure(Failure.Code.INVALID);
        return root.resolve(key.substring(0, 2)).resolve(key.substring(2, 4)).resolve(key);
    }

    boolean fresh(Entry entry) {
        return entry != null && !entry.url().isEmpty() && !entry.type().equals("corrupt")
                && System.currentTimeMillis() - entry.accessed() < 60000;
    }

    Entry entry(String key) {
        return entries.get(key);
    }

    Collection<Entry> list() {
        return entries.values();
    }

    String paired(String id) {
        return id == null ? null : pairs.get(id);
    }

    synchronized long used() {
        return used;
    }

    long free() throws IOException {
        return Files.getFileStore(root).getUsableSpace();
    }

    synchronized void configure(Policy next) throws IOException {
        next.save(root);
        policy = next;
    }

    private synchronized void replace(String key, Entry next) {
        Entry old = entries.remove(key);
        if (old != null) {
            used -= old.bytes();
            if (old.pair() != null && (next == null || !old.pair().equals(next.pair()))) {
                pairs.remove(old.pair(), key);
            }
        }
        if (next != null) {
            entries.put(key, next);
            used += next.bytes();
            if (next.pair() != null && next.type().startsWith("video/")) pairs.put(next.pair(), key);
        }
    }

    void refresh(String key) throws IOException {
        Path dir = dir(key);
        Path original = dir.resolve("original");
        if (!Files.exists(original)) {
            replace(key, null);
            return;
        }
        long total = 0;
        long derived = 0;
        try (var files = Files.list(dir)) {
            for (Path file : files.toList()) {
                long size = Files.size(file);
                total += size;
                if (derived(file)) derived += size;
            }
        }
        String url = Files.exists(dir.resolve("source")) ? Files.readString(dir.resolve("source")) : "";
        String type;
        try {
            type = io.mediadock.media.MediaFile.identify(original);
        } catch (Failure failure) {
            type = "corrupt";
        }
        String pair = Files.exists(dir.resolve("pair")) ? Files.readString(dir.resolve("pair")) : null;
        boolean motion = Files.exists(dir.resolve("motion.mp4")) || Files.exists(dir.resolve("embedded"));
        replace(key, new Entry(key, url, type, total, derived, Files.getLastModifiedTime(dir).toMillis(), pair, motion));
    }

    void touch(Origin origin) throws IOException {
        Entry entry = entries.get(origin.key());
        Path dir = dir(origin.key());
        if (entry == null || entry.url().isEmpty()) {
            Files.writeString(dir.resolve("source"), origin.uri().toASCIIString());
            refresh(origin.key());
        } else {
            touch(entry);
        }
    }

    void touch(Entry entry) throws IOException {
        if (System.currentTimeMillis() - entry.accessed() > 60000) {
            Files.setLastModifiedTime(dir(entry.key()), FileTime.from(Instant.now()));
            refresh(entry.key());
        }
    }

    private boolean derived(Path path) {
        return path.getFileName().toString().startsWith("image-") || path.endsWith("motion.mp4")
                || path.endsWith("browser.mp4");
    }

    void remove(String key, boolean derivativesOnly) throws IOException {
        Path path = dir(key);
        Entry entry = entries.get(key);
        if (Files.isDirectory(path)) {
            try (var files = Files.list(path)) {
                for (Path file : files.toList()) {
                    if (derived(file) || !derivativesOnly && !file.endsWith("original")) Files.deleteIfExists(file);
                }
            }
            if (derivativesOnly && entry != null) {
                Files.setLastModifiedTime(path, FileTime.fromMillis(entry.accessed()));
            } else if (!derivativesOnly) {
                Files.deleteIfExists(path.resolve("original"));
                Files.deleteIfExists(path);
            }
        }
        refresh(key);
    }

    // Writers hold one stripe. Never wait for another stripe while trimming.
    synchronized void trim(long incoming, String protectedKey) throws IOException {
        Entry protectedEntry = entries.get(protectedKey);
        if (incoming > policy.capacity() || incoming > 0 && protectedEntry != null
                && protectedEntry.bytes() > policy.capacity() - incoming) throw new Failure(STORAGE);
        long now = System.currentTimeMillis();
        long expiry = policy.ttlDays() == 0 ? 0 : now - Duration.ofDays(policy.ttlDays()).toMillis();
        if (expiry == 0 && fits(incoming)) return;
        var oldest = entries.values().stream().sorted(Comparator.comparingLong(Entry::accessed)).toList();
        for (boolean derivativesOnly : List.of(true, false)) {
            for (Entry candidate : oldest) {
                String key = candidate.key();
                boolean expired = candidate.accessed() < expiry;
                if (!expired && fits(incoming)) break;
                if (reading.containsKey(key) || key.equals(protectedKey) || derivativesOnly && (expired || candidate.derived() == 0)) continue;
                var lock = lock(key);
                if (lock.isHeldByCurrentThread() || !lock.tryLock()) continue;
                try {
                    Entry current = entries.get(key);
                    if (current != null && current.accessed() <= candidate.accessed()) remove(key, derivativesOnly);
                } finally {
                    lock.unlock();
                }
            }
        }
        if (!fits(incoming)) throw new Failure(STORAGE);
    }

    private boolean fits(long incoming) throws IOException {
        return used <= policy.capacity() - incoming && free() >= policy.reserve();
    }
}
