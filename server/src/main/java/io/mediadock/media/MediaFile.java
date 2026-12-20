package io.mediadock.media;

import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import io.mediadock.error.Failure;

public record MediaFile(Path path, String type) {
    public static String identify(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            String header = new String(input.readNBytes(16), StandardCharsets.ISO_8859_1);
            if (header.startsWith("\u00ff\u00d8\u00ff")) return "image/jpeg";
            if (header.startsWith("\u0089PNG")) return "image/png";
            if (header.startsWith("GIF8")) return "image/gif";
            if (header.startsWith("RIFF") && header.startsWith("WEBP", 8)) return "image/webp";
            if (header.startsWith("ftyp", 4)) {
                return switch (header.substring(8, Math.min(12, header.length()))) {
                    case "avif", "avis" -> "image/avif";
                    case "heic", "heix", "mif1" -> "image/heic";
                    case "qt  " -> "video/quicktime";
                    default -> "video/mp4";
                };
            }
            throw new Failure(Failure.Code.TYPE);
        }
    }
}
