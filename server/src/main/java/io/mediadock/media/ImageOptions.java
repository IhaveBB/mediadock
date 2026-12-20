package io.mediadock.media;

import io.mediadock.error.Failure;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import static io.mediadock.error.Failure.Code.*;

public record ImageOptions(Integer width, Integer height, Integer quality, String format) {
    private static final Semaphore PROCESSORS = new Semaphore(2);

    public ImageOptions {
        check(width, 8192);
        check(height, 8192);
        check(quality, 100);
        if (format != null && !List.of("jpeg", "png", "webp").contains(format)) throw new Failure(INVALID);
    }

    private static void check(Integer value, int max) {
        if (value != null && (value < 1 || value > max)) throw new Failure(INVALID);
    }

    public boolean original() {
        return width == null && height == null && quality == null && format == null;
    }

    public String name() {
        return "image-" + width + "-" + height + "-" + quality + "-" + format;
    }

    public void render(MediaFile source, Path output) throws IOException {
        String target = format != null ? format : source.type().substring(6);
        if (!List.of("image/jpeg", "image/png", "image/webp").contains(source.type())) throw new Failure(TYPE);
        int q = quality == null ? 85 : quality;
        String scale = "scale=" + (width == null ? -1 : width) + ":" + (height == null ? -1 : height);
        var args = new java.util.ArrayList<>(List.of("ffmpeg", "-nostdin", "-loglevel", "error",
                "-protocol_whitelist", "file", "-threads", "1", "-max_pixels", "64000000",
                "-f", (source.type().equals("image/jpeg") ? "jpeg_pipe" : source.type().substring(6) + "_pipe"), "-i", source.path().toString(), "-frames:v", "1", "-threads", "1"));
        if (width != null || height != null) args.addAll(List.of("-vf", scale));
        switch (target) {
            case "webp" -> args.addAll(List.of("-c:v", "libwebp", "-quality", String.valueOf(q)));
            case "jpeg" -> args.addAll(List.of("-c:v", "mjpeg", "-q:v", String.valueOf(31 - q * 29 / 100)));
            case "png" -> args.addAll(List.of("-c:v", "png"));
            default -> throw new Failure(TYPE);
        }
        args.addAll(List.of("-f", "image2", "-y", output.toString()));
        PROCESSORS.acquireUninterruptibly();
        try {
            var process = new ProcessBuilder(args).start();
            try {
                if (!process.waitFor(30, TimeUnit.SECONDS)) throw new Failure(PROCESS);
                if (process.exitValue() != 0) {
                    String error = new String(process.getErrorStream().readNBytes(4096), java.nio.charset.StandardCharsets.UTF_8);
                    throw new Failure(error.contains("Unknown encoder") ? CODEC : PROCESS);
                }
            } finally {
                process.destroyForcibly();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new Failure(PROCESS);
        } catch (IOException ex) {
            throw new Failure(CODEC);
        } finally {
            PROCESSORS.release();
        }
    }
}
