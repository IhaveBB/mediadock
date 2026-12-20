package io.mediadock.cache;

import io.mediadock.Settings;
import io.mediadock.error.Failure;
import io.mediadock.media.*;
import io.mediadock.source.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import static io.mediadock.error.Failure.Code.*;
import static java.nio.file.StandardCopyOption.*;

@Service
public class MediaCache {
    private final Path root;
    private final OriginClient client;
    private final ReentrantLock[] locks = Stream.generate(ReentrantLock::new).limit(1024).toArray(ReentrantLock[]::new);
    private final Map<String, Retry> cooldown = new ConcurrentHashMap<>();
    private final LongAdder hits = new LongAdder();
    private final LongAdder downloads = new LongAdder();

    private record Retry(long until, Failure.Code code) {}

    public MediaCache(Settings settings, OriginClient client) {
        this.root = settings.root().toAbsolutePath().normalize();
        this.client = client;
    }

    public Map<String, Long> stats() {
        return Map.of("hits", hits.sum(), "downloads", downloads.sum());
    }

    public MediaFile file(Origin origin, ImageOptions options) {
        if (options.original()) return original(origin);
        return locked(origin, dir -> {
            Path target = dir.resolve(options.name());
            if (!Files.exists(target)) {
                var source = load(origin, dir);
                publish(target, temp -> options.render(source, temp));
            }
            return read(target);
        });
    }

    public MediaFile motion(Origin origin) {
        return locked(origin, dir -> {
            Path target = dir.resolve("motion.mp4");
            if (!Files.exists(target)) {
                Path photo = load(origin, dir).path();
                publish(target, temp -> MotionPhoto.find(photo).extract(photo, temp));
            }
            return read(target);
        });
    }

    public MediaFile original(Origin origin) {
        return locked(origin, dir -> load(origin, dir));
    }

    private MediaFile load(Origin origin, Path dir) throws IOException {
        Path target = dir.resolve("original");
        if (Files.exists(target)) {
            hits.increment();
            return read(target);
        }
        var retry = cooldown.get(origin.key());
        if (retry != null && retry.until() > System.nanoTime()) throw new Failure(retry.code());
        try {
            publish(target, temp -> client.download(origin, temp));
            downloads.increment();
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
        locked(origin, dir -> {
            cooldown.remove(origin.key());
            if (Files.isDirectory(dir)) {
                try (var files = Files.list(dir)) {
                    for (Path path : files.toList()) {
                        if (!path.endsWith("original")) Files.deleteIfExists(path);
                    }
                }
                Files.deleteIfExists(dir.resolve("original"));
                Files.deleteIfExists(dir);
            }
            return null;
        });
    }

    private MediaFile read(Path path) throws IOException {
        return new MediaFile(path, MediaFile.identify(path));
    }

    // The same origin lock protects publication, derivative creation and eviction.
    private MediaFile locked(Origin origin, Operation operation) {
        String key = origin.key();
        var lock = locks[Math.floorMod(key.hashCode(), locks.length)];
        lock.lock();
        try {
            return operation.run(root.resolve(key.substring(0, 2)).resolve(key.substring(2, 4)).resolve(key));
        } catch (IOException ex) {
            throw new Failure(STORAGE);
        } finally {
            lock.unlock();
        }
    }

    private void publish(Path target, Writer writer) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "pending-", ".part");
        try {
            writer.write(temp);
            MediaFile.identify(temp);
            Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private interface Operation {
        MediaFile run(Path dir) throws IOException;
    }

    private interface Writer {
        void write(Path path) throws IOException;
    }
}
