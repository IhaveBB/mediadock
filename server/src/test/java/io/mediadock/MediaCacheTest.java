package io.mediadock;

import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import io.mediadock.media.*;
import io.mediadock.source.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;
import static org.junit.jupiter.api.Assertions.*;

class MediaCacheTest {
    @TempDir Path directory;
    Settings settings;
    Origin origin;
    byte[] photo;
    AtomicInteger requests = new AtomicInteger();
    OriginClient client = (source, path) -> {
        requests.incrementAndGet();
        try {
            Files.write(path, photo);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    };

    @BeforeEach
    void setup() throws IOException {
        settings = new Settings(directory, Set.of("photos.example"), "", DataSize.ofMegabytes(10), 2);
        origin = Origin.parse("https://photos.example/a.jpg", settings);
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "jpg", output);
        photo = output.toByteArray();
    }

    @Test
    void oneHundredReadersAndRestart() throws Exception {
        var cache = new MediaCache(settings, client);
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var reads = new ArrayList<Future<byte[]>>();
            for (int i = 0; i < 100; i++) {
                reads.add(pool.submit(() -> {
                    gate.await();
                    return Files.readAllBytes(cache.original(origin).path());
                }));
            }
            gate.countDown();
            for (var read : reads) assertArrayEquals(photo, read.get(10, TimeUnit.SECONDS));
        }
        var restarted = new MediaCache(settings, client);
        restarted.original(origin);
        assertEquals(1, requests.get());
        restarted.evict(origin);
        restarted.original(origin);
        assertEquals(2, requests.get());
    }

    @Test
    void interruptedDownloadIsNeverPublished() throws IOException {
        var cache = new MediaCache(settings, (source, temp) -> {
            client.download(source, temp);
            throw new Failure(Failure.Code.UPSTREAM);
        });
        for (int i = 0; i < 3; i++) assertThrows(Failure.class, () -> cache.original(origin));
        assertEquals(1, requests.get());
        try (var entries = Files.walk(directory)) {
            assertTrue(entries.noneMatch(Files::isRegularFile));
        }
    }

    @Test
    void embeddedVideoAndDerivativesShareTheOriginal() throws Exception {
        var output = new ByteArrayOutputStream();
        var stream = new DataOutputStream(output);
        for (var box : List.of("ftyp", "moov", "mdat")) {
            stream.writeInt(12);
            stream.writeBytes(box);
            stream.writeBytes("isom");
        }
        byte[] video = output.toByteArray();
        output.reset();
        output.write(photo);
        output.write(video);
        photo = output.toByteArray();
        var cache = new MediaCache(settings, client);
        assertArrayEquals(video, Files.readAllBytes(cache.motion(origin).path()));
        assertArrayEquals(photo, Files.readAllBytes(cache.original(origin).path()));
        assertEquals(1, requests.get());
    }

    @Test
    void explicitResizeOnly() throws Exception {
        Assumptions.assumeTrue(Arrays.stream(System.getenv("PATH").split(File.pathSeparator))
                .anyMatch(dir -> Files.isExecutable(Path.of(dir, "ffmpeg"))));
        var cache = new MediaCache(settings, client);
        var image = cache.file(origin, new ImageOptions(20, null, null, "png"));
        assertEquals(10, ImageIO.read(image.path().toFile()).getHeight());
        if (Boolean.getBoolean("test.webp")) {
            var webp = cache.file(origin, new ImageOptions(20, null, 82, "webp"));
            assertEquals("image/webp", webp.type());
        }
        assertThrows(Failure.class, () -> cache.motion(origin));
        assertArrayEquals(photo, Files.readAllBytes(cache.original(origin).path()));
        assertEquals(1, requests.get());
    }

    @Test
    void exactHostsAndQueryKeys() {
        assertThrows(Failure.class, () -> Origin.parse("https://photos.example.other.com/", settings));
        assertNotEquals(origin.key(), Origin.parse(origin.uri() + "?v=2", settings).key());
        assertEquals(origin.key(), Origin.parse(origin.uri() + "#test", settings).key());
    }
}
