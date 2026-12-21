package io.mediadock.media;

import io.mediadock.error.Failure;
import java.io.*;
import java.nio.file.*;
import java.util.Set;
import static io.mediadock.error.Failure.Code.NO_MOTION;

public final class MotionPhoto {
    private static final Set<String> BOXES = Set.of("ftyp", "moov", "mdat", "free", "skip",
            "wide", "uuid", "moof", "sidx", "mfra");

    private MotionPhoto() {}

    public record Clip(long offset, long size) {
        public void extract(Path photo, Path output) throws IOException {
            try (var input = Files.newInputStream(photo); var out = Files.newOutputStream(output)) {
                input.skipNBytes(offset);
                byte[] block = new byte[65536];
                long remaining = size;
                while (remaining > 0) {
                    int length = (int) Math.min(remaining, block.length);
                    if (input.readNBytes(block, 0, length) != length) throw new EOFException();
                    out.write(block, 0, length);
                    remaining -= length;
                }
            }
        }
    }

    // A resized JPEG can still contain the XMP flag. Require complete MP4 boxes.
    public static Clip find(Path photo) throws IOException {
        return find(photo, 0);
    }

    static Clip find(Path photo, long tail) throws IOException {
        if (!MediaFile.identify(photo).startsWith("image/")) throw new Failure(NO_MOTION);
        try (var input = new BufferedInputStream(Files.newInputStream(photo));
             var file = new RandomAccessFile(photo.toFile(), "r")) {
            if (tail > 8 && tail < file.length()) {
                var hinted = inspect(file, file.length() - tail);
                if (hinted != null) return hinted;
            }
            int marker = 0;
            long offset = 0;
            for (int next; (next = input.read()) != -1; offset++) {
                marker = (marker << 8) | next;
                if (marker == 0x66747970 && offset >= 8) {
                    var clip = inspect(file, offset - 7);
                    if (clip != null) return clip;
                }
            }
        }
        throw new Failure(NO_MOTION);
    }

    private static Clip inspect(RandomAccessFile file, long start) throws IOException {
        long position = start;
        long length = file.length();
        boolean movie = false;
        boolean data = false;
        while (length - position >= 8) {
            file.seek(position);
            long size = Integer.toUnsignedLong(file.readInt());
            byte[] name = new byte[4];
            file.readFully(name);
            String box = new String(name, java.nio.charset.StandardCharsets.US_ASCII);
            if (position == start && !box.equals("ftyp")) return null;
            if (!BOXES.contains(box)) break;
            if (size == 1 && length - position >= 16) {
                size = file.readLong();
                if (size < 16) return null;
            }
            if (size < 8 || size > length - position) return null;
            movie |= box.equals("moov");
            data |= box.equals("mdat");
            position += size;
        }
        return movie && data ? new Clip(start, position - start) : null;
    }
}
