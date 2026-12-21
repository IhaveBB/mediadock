package io.mediadock.api;

import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import io.mediadock.source.Access;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Service;

@Service
public class Warmups implements AutoCloseable {
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(3, 3, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(300), Thread.ofVirtual().factory());
    private final Map<UUID, List<Item>> jobs = new LinkedHashMap<>();
    private final MediaCache cache;
    private final Access access;

    public Warmups(MediaCache cache, Access access) {
        this.cache = cache;
        this.access = access;
    }

    public static class Item {
        public final String url;
        public volatile String code = "QUEUED";
        Item(String url) {
            this.url = url;
        }
    }

    synchronized UUID submit(List<String> urls) {
        if (urls.isEmpty() || urls.size() > 100 || urls.stream().anyMatch(Objects::isNull)
                || pool.getQueue().remainingCapacity() < urls.size()) throw new Failure(Failure.Code.INVALID);
        var id = UUID.randomUUID();
        var items = urls.stream().distinct().map(Item::new).toList();
        jobs.put(id, items);
        if (jobs.size() > 30) jobs.remove(jobs.keySet().iterator().next());
        for (Item item : items) pool.execute(() -> process(item));
        return id;
    }

    private void process(Item item) {
        item.code = "RUNNING";
        try {
            cache.inspect(access.admin(item.url));
            item.code = "OK";
        } catch (Failure ex) {
            item.code = ex.code.name();
        } catch (RuntimeException ex) {
            item.code = "INTERNAL";
        }
    }

    synchronized Map<UUID, List<Item>> jobs() {
        return new LinkedHashMap<>(jobs);
    }

    public void close() {
        pool.shutdownNow();
    }
}
