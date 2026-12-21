package io.mediadock;

import io.mediadock.cache.MediaCache;
import io.mediadock.cache.Policy;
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

    @Test
    void evictionIntegrityAndRecovery() throws Exception {
        var cache = new MediaCache(settings, client);
        var path = cache.original(origin).path();
        assertTrue(cache.verify(origin.key()));
        Files.write(path, new byte[]{1}, StandardOpenOption.APPEND);
        assertFalse(cache.verify(origin.key()));
        Path temp = Files.createTempFile(path.getParent(), "pending-", ".part");
        var reopened = new MediaCache(settings, client);
        assertFalse(Files.exists(temp));
        assertEquals(1, reopened.resources().size());
        reopened.configure(new Policy(1, 0, 0, 60, settings.hosts()));
        Runnable release = reopened.retain(reopened.original(origin));
        assertThrows(Failure.class, reopened::sweep);
        assertTrue(Files.exists(path));
        release.run();
        reopened.sweep();
        assertFalse(Files.exists(path));
        assertEquals(1, new MediaCache(settings, client).policy().capacity());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="samples", matches=".+")
    void realDeviceFixtures() throws Exception {
        Path samples = Path.of(System.getProperty("samples"));
        var cache = new MediaCache(settings, (source, destination) -> {
            try {
                Files.copy(samples.resolve(source.uri().getPath().substring(1)), destination,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        Origin apple = Origin.parse("https://photos.example/1.HEIC", settings);
        var still = cache.inspect(apple);
        assertFalse(cache.paired(still));
        cache.inspect(Origin.parse("https://photos.example/2.MOV", settings));
        assertTrue(cache.paired(still));
        var playable = cache.motion(apple, true, ignored -> true);
        assertEquals("video/mp4", playable.type());
        assertTrue(cache.verify(apple.key()));
        try (var files = Files.list(samples)) {
            for (Path sample : files.filter(f -> !f.endsWith("1.HEIC") && !f.endsWith("2.MOV")).toList()) {
                var item = Origin.parse("https://photos.example/" + sample.getFileName(), settings);
                assertNotNull(cache.inspect(item).clip(), sample.toString());
                var video = cache.motion(item);
                assertEquals(0, new ProcessBuilder("ffprobe", "-v", "error", video.path().toString())
                        .inheritIO().start().waitFor(), sample.toString());
            }
        }
    }

    @Test
    void trimsDerivativesBeforeOriginalsAndExpiresIdleFiles() throws Exception {
        var cache = new MediaCache(settings, client);
        Path file = cache.original(origin).path();
        Path derivative = file.resolveSibling("image-test");
        Files.write(derivative, photo);
        var reopened = new MediaCache(settings, client);
        long bytes = reopened.stats().get("used");
        reopened.configure(new Policy(bytes - 1, 0, 0, 60, settings.hosts()));
        reopened.sweep();
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(derivative));
        Files.setLastModifiedTime(file.getParent(), java.nio.file.attribute.FileTime.fromMillis(1));
        var expired = new MediaCache(settings, client);
        expired.configure(new Policy(bytes, 0, 1, 60, settings.hosts()));
        expired.sweep();
        assertFalse(Files.exists(file));
    }
}
