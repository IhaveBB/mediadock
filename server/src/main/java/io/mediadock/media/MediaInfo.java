package io.mediadock.media;

import io.mediadock.error.Failure;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import tools.jackson.databind.JsonNode;
import static io.mediadock.error.Failure.Code.*;

public record MediaInfo(String type, long bytes, Integer width, Integer height, String camera,
                        String identifier, Double duration, String codec, MotionPhoto.Clip clip) {
    public static MediaInfo inspect(MediaFile source) throws IOException {
        Path path = source.path();
        Path saved = path.resolveSibling("metadata.json");
        if (Files.exists(saved)) {
            try {
                var info = MediaTools.JSON.readValue(saved.toFile(), MediaInfo.class);
                if (info.bytes == Files.size(path)) return info;
            } catch (tools.jackson.core.JacksonException ignored) {
                // Rebuild incomplete metadata from the immutable original.
            }
        }
        JsonNode tags;
        try {
            tags = MediaTools.probe(path);
        } catch (Failure ex) {
            if (ex.code != CODEC && ex.code != PROCESS) throw ex;
            tags = MediaTools.JSON.createObjectNode();
        }
        MotionPhoto.Clip clip = null;
        try {
            clip = MotionPhoto.find(path, offset(tags));
        } catch (Failure ex) {
            if (ex.code != NO_MOTION) throw ex;
        }
        var info = new MediaInfo(source.type(), Files.size(path), number(tags, "ImageWidth"),
                number(tags, "ImageHeight"), tags.path("Model").asString(null),
                tags.path("ContentIdentifier").asString(null),
                tags.has("Duration") ? tags.get("Duration").asDouble() : null,
                tags.path("CompressorID").asString(null), clip);
        if (!tags.isEmpty()) {
            Path temp = Files.createTempFile(path.getParent(), "metadata-", ".part");
            try {
                if (clip != null) Files.writeString(path.resolveSibling("embedded"), Long.toString(clip.size()));
                if (info.identifier != null) Files.writeString(path.resolveSibling("pair"), info.identifier);
                MediaTools.JSON.writeValue(temp.toFile(), info);
                Files.move(temp, saved, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        return info;
    }

    private static Integer number(JsonNode node, String field) {
        return node.has(field) ? node.path(field).asInt() : null;
    }

    // Container:Directory may include an HDR gain map before the motion item.
    private static long offset(JsonNode tags) {
        var names = tags.path("DirectoryItemSemantic");
        var lengths = tags.path("DirectoryItemLength");
        if (names.isArray() && lengths.isArray() && names.size() == lengths.size()) {
            long tail = 0;
            for (int i = names.size() - 1; i > 0; i--) {
                tail += lengths.get(i).asLong();
                if ("MotionPhoto".equals(names.get(i).asString())) return tail;
            }
        }
        return tags.path("MicroVideoOffset").asLong(0);
    }
}
