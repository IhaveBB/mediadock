package io.mediadock.api;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import io.mediadock.Settings;
import io.mediadock.cache.MediaCache;
import io.mediadock.error.Failure;
import io.mediadock.media.*;
import io.mediadock.source.Origin;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1")
@CrossOrigin(origins = "*")
public class MediaController {
    private final MediaCache cache;
    private final Settings settings;

    public MediaController(MediaCache cache, Settings settings) {
        this.cache = cache;
        this.settings = settings;
    }

    @GetMapping("/file/{source}")
    ResponseEntity<FileSystemResource> file(@PathVariable String source,
            @RequestParam(required = false) Integer w, @RequestParam(required = false) Integer h,
            @RequestParam(required = false) Integer q, @RequestParam(required = false) String format) {
        return serve(cache.file(Origin.decode(source, settings), new ImageOptions(w, h, q, format)));
    }

    @GetMapping("/motion/{source}")
    ResponseEntity<FileSystemResource> motion(@PathVariable String source) {
        return serve(cache.motion(Origin.decode(source, settings)));
    }

    @GetMapping("/metadata/{source}")
    Map<String, Object> metadata(@PathVariable String source) throws IOException {
        var file = cache.original(Origin.decode(source, settings));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", file.type());
        result.put("bytes", Files.size(file.path()));
        try {
            result.put("motion", MotionPhoto.find(file.path()).size() > 0);
        } catch (Failure ex) {
            if (ex.code != Failure.Code.NO_MOTION) throw ex;
            result.put("motion", false);
        }
        if (file.type().equals("image/jpeg")) {
            try {
                var metadata = ImageMetadataReader.readMetadata(file.path().toFile());
                var jpeg = metadata.getFirstDirectoryOfType(com.drew.metadata.jpeg.JpegDirectory.class);
                if (jpeg != null) {
                    result.put("width", jpeg.getImageWidth());
                    result.put("height", jpeg.getImageHeight());
                }
                var exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
                if (exif != null) result.put("camera", exif.getString(ExifIFD0Directory.TAG_MODEL));
            } catch (com.drew.imaging.ImageProcessingException | com.drew.metadata.MetadataException ignored) {
                // Partial metadata is still useful for malformed EXIF.
            }
        }
        return result;
    }

    private ResponseEntity<FileSystemResource> serve(MediaFile file) {
        var resource = new FileSystemResource(file.path());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.type()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noCache()).lastModified(file.path().toFile().lastModified())
                .body(resource);
    }
}
