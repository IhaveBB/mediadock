package io.mediadock.api;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class Traffic extends OncePerRequestFilter {
    static final String RELEASE = Traffic.class.getName() + ".release";
    public record Event(long time, String operation, int status, long millis, long bytes) {}
    private final Deque<Event> recent = new ArrayDeque<>();
    private final SortedMap<Long, long[]> hours = new TreeMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/v1/")) {
            chain.doFilter(request, response);
            return;
        }
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (request.getAttribute(RELEASE) instanceof Runnable release) release.run();
        }
        String length = response.getHeader("Content-Length");
        long bytes = request.getMethod().equals("GET") && response.getStatus() < 300 && length != null
                ? Long.parseLong(length) : 0;
        String operation = path.split("/", 4)[2];
        record(new Event(System.currentTimeMillis(), operation.substring(0, Math.min(24, operation.length())), response.getStatus(),
                (System.nanoTime() - start) / 1000000, bytes));
    }

    private synchronized void record(Event event) {
        recent.addFirst(event);
        if (recent.size() > 100) recent.removeLast();
        long hour = event.time / 3600000;
        hours.headMap(hour - 23).clear();
        long[] totals = hours.computeIfAbsent(hour, ignored -> new long[2]);
        totals[0]++;
        totals[1] += event.bytes;
    }

    public synchronized Map<String, Object> snapshot() {
        long now = Instant.now().toEpochMilli() / 3600000;
        var trend = new ArrayList<long[]>();
        for (long hour = now - 23; hour <= now; hour++) {
            var point = hours.getOrDefault(hour, new long[2]);
            trend.add(new long[]{hour * 3600000, point[0], point[1]});
        }
        return Map.of("events", List.copyOf(recent), "trend", trend);
    }
}
