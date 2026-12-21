package io.mediadock.cache;

import io.mediadock.Settings;
import io.mediadock.error.Failure;
import io.mediadock.media.*;
import io.mediadock.source.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import static io.mediadock.error.Failure.Code.*;
import static java.nio.file.StandardCopyOption.*;

@Service
public class MediaCache {
    private final CacheIndex index;
    private final OriginClient client;
    private final Map<String, Retry> cooldown = new ConcurrentHashMap<>();
    private final LongAdder hits = new LongAdder();
    private final LongAdder downloads = new LongAdder();
    private final LongAdder received = new LongAdder();
    private record Retry(long until, Failure.Code code) {}

    public MediaCache(Settings settings, OriginClient client) {
        index = new CacheIndex(settings);
        this.client = client;
    }

    public Map<String, Long> stats() throws IOException {
        return Map.of("hits", hits.sum(), "downloads", downloads.sum(), "received", received.sum(),
                "used", index.used(), "free", index.free(), "count", (long) index.list().size());
    }

    public Policy policy() {
        return index.policy;
    }

    public void configure(Policy next) throws IOException {
        if (next.reserve() > index.free() + index.used()) throw new Failure(INVALID);
        index.configure(next);
    }

    public List<?> resources() {
        return index.list().stream().sorted(Comparator.comparingLong(CacheIndex.Entry::accessed).reversed()).toList();
    }

    @Scheduled(fixedDelay = 60000)
    public void sweep() throws IOException {
        index.trim(0, "");
    }

    public Runnable retain(MediaFile file) {
        String key = file.path().getParent().getFileName().toString();
        index.retain(key);
        return () -> index.release(key);
    }

    public MediaFile file(Origin origin, ImageOptions options) {
        if (options.original()) return original(origin);
        return locked(origin.key(), dir -> {
            var source = load(origin, dir);
            Path target = dir.resolve(options.name());
            if (!Files.exists(target)) publish(origin.key(), target, temp -> options.render(source, temp));
            return read(target);
        });
    }

    public MediaInfo inspect(Origin origin) {
        return locked(origin.key(), dir -> {
            var source = load(origin, dir);
            boolean fresh = !Files.exists(dir.resolve("metadata.json"));
            MediaInfo info = MediaInfo.inspect(source);
            if (fresh) index.refresh(origin.key());
            return info;
        });
    }

    public boolean paired(MediaInfo info) {
        return info.type().startsWith("image/") && index.paired(info.identifier()) != null;
    }

    public MediaFile motion(Origin origin) {
        return motion(origin, false, ignored -> true);
    }

    public MediaFile motion(Origin origin, boolean compatible, java.util.function.Predicate<String> allowed) {
        var info = inspect(origin);
        boolean video = info.type().startsWith("video/");
        String key = video || info.clip() != null ? origin.key() : index.paired(info.identifier());
        if (key == null) throw new Failure(NO_MOTION);
        return locked(key, dir -> {
            Path source = dir.resolve("original");
            if (!Files.exists(source)) throw new Failure(NO_MOTION);
            if (!key.equals(origin.key())) {
                var entry = index.entry(key);
                if (entry == null || entry.url().isBlank()) throw new Failure(NO_MOTION);
                if (!allowed.test(entry.url())) throw new Failure(DENIED);
                index.touch(entry);
                var paired = MediaInfo.inspect(read(source));
                if (!Objects.equals(info.identifier(), paired.identifier())) throw new Failure(NO_MOTION);
            }
            Path clip = info.clip() == null ? source : dir.resolve("motion.mp4");
            if (!Files.exists(clip)) publish(key, clip, temp -> info.clip().extract(source, temp));
            if (!compatible) return read(clip);
            Path target = dir.resolve("browser.mp4");
            if (!Files.exists(target)) publish(key, target, temp -> MediaTools.transcode(clip, temp));
            return read(target);
        });
    }

    public MediaFile original(Origin origin) {
        var entry = index.entry(origin.key());
        Path path = index.dir(origin.key()).resolve("original");
        if (index.fresh(entry) && Files.isRegularFile(path)) {
            hits.increment();
            return new MediaFile(path, entry.type());
        }
        return locked(origin.key(), dir -> load(origin, dir));
    }

    private MediaFile load(Origin origin, Path dir) throws IOException {
        Path target = dir.resolve("original");
        if (Files.exists(target)) {
            index.touch(origin);
            hits.increment();
            return read(target);
        }
        var retry = cooldown.get(origin.key());
        if (retry != null && retry.until() > System.nanoTime()) throw new Failure(retry.code());
        try {
            publish(origin.key(), target, temp -> client.download(origin, temp));
            index.touch(origin);
            downloads.increment();
            received.add(Files.size(target));
            cooldown.remove(origin.key());
            return read(target);
        } catch (Failure ex) {
            if (cooldown.size() >= 4096) cooldown.entrySet().removeIf(e -> e.getValue().until() <= System.nanoTime());
            if (cooldown.size() < 4096) {
                cooldown.put(origin.key(), new Retry(System.nanoTime() + TimeUnit.MINUTES.toNanos(1), ex.code));
            }
            throw ex;
        }
    }

    public void evict(Origin origin) {
        remove(origin.key(), false);
    }

    public void remove(String key, boolean derivativesOnly) {
        locked(key, dir -> {
            cooldown.remove(key);
            index.remove(key, derivativesOnly);
            return null;
        });
    }

    public boolean verify(String key) {
        return locked(key, dir -> {
            Path original = dir.resolve("original");
            if (!Files.exists(original)) throw new Failure(INVALID);
            String digest = checksum(original);
            Path saved = dir.resolve("sha256");
            if (Files.exists(saved)) return Files.readString(saved).equals(digest);
            read(original);
            Files.writeString(saved, digest);
            index.refresh(key);
            return true;
        });
    }

    private String checksum(Path file) throws IOException {
        try (var stream = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-256");
            new DigestInputStream(stream, digest).transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private MediaFile read(Path path) throws IOException {
        return new MediaFile(path, MediaFile.identify(path));
    }

    private <T> T locked(String key, Operation<T> operation) {
        var lock = index.lock(key);
        lock.lock();
        try {
            return operation.run(index.dir(key));
        } catch (IOException ex) {
            throw new Failure(STORAGE);
        } finally {
            lock.unlock();
        }
    }

    private void publish(String key, Path target, Writer writer) throws IOException {
        index.trim(0, key);
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "pending-", ".part");
        try {
            writer.write(temp);
            MediaFile.identify(temp);
            String digest = target.endsWith("original") ? checksum(temp) : null;
            synchronized (index) {
                index.trim(Files.size(temp) + 8192, key);
                if (digest != null) Files.writeString(target.resolveSibling("sha256"), digest);
                Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
                index.refresh(key);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private interface Operation<T> {
        T run(Path dir) throws IOException;
    }

    private interface Writer {
        void write(Path path) throws IOException;
    }
}
