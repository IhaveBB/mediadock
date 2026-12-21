package io.mediadock.media;

import io.mediadock.error.Failure;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static io.mediadock.error.Failure.Code.*;

public final class MediaTools {
    static final JsonMapper JSON = new JsonMapper();
    private static final Semaphore slots = new Semaphore(2);

    private MediaTools() {}

    static JsonNode probe(Path file) {
        String binary = System.getenv().getOrDefault("MEDIA_EXIFTOOL", "exiftool");
        var output = run(List.of(binary, "-j", "-n", "-ContentIdentifier", "-ImageWidth", "-ImageHeight",
                "-Model", "-MicroVideoOffset", "-DirectoryItemSemantic", "-DirectoryItemLength",
                "-DirectoryItemPadding", "-Duration", "-CompressorID", "-Rotation", file.toString()));
        return JSON.readTree(output).get(0);
    }

    public static void transcode(Path source, Path target) {
        run(List.of("ffmpeg", "-nostdin", "-v", "error", "-threads", "1", "-protocol_whitelist", "file",
                "-f", "mov", "-max_pixels", "64000000", "-i", source.toString(),
                "-map", "0:v:0", "-map", "0:a:0?", "-c:v", "libx264", "-threads", "2",
                "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-pix_fmt", "yuv420p",
                "-preset", "veryfast", "-crf", "21", "-c:a", "aac", "-movflags", "+faststart",
                "-f", "mp4", "-y", target.toString()));
    }

    private static byte[] run(List<String> command) {
        slots.acquireUninterruptibly();
        try {
            var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                var output = CompletableFuture.supplyAsync(() -> {
                    try (var stream = process.getInputStream()) {
                        return stream.readNBytes(65536);
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                });
                if (!process.waitFor(90, TimeUnit.SECONDS) || process.exitValue() != 0) throw new Failure(PROCESS);
                return output.join();
            } finally {
                process.destroyForcibly();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new Failure(PROCESS);
        } catch (IOException ex) {
            throw new Failure(CODEC);
        } finally {
            slots.release();
        }
    }
}
