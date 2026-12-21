package io.mediadock.api;

import io.mediadock.cache.MediaCache;
import io.mediadock.media.*;
import io.mediadock.source.Access;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1")
@CrossOrigin(origins = "*")
public class MediaController {
    private final MediaCache cache;
    private final Access access;

    public MediaController(MediaCache cache, Access access) {
        this.cache = cache;
        this.access = access;
    }

    @GetMapping("/file/{source}")
    ResponseEntity<FileSystemResource> file(@PathVariable String source, HttpServletRequest request,
            @RequestParam(required = false) Integer w, @RequestParam(required = false) Integer h,
            @RequestParam(required = false) Integer q, @RequestParam(required = false) String format) throws IOException {
        return serve(request, cache.file(access.resolve(source, request), new ImageOptions(w, h, q, format)));
    }

    @GetMapping("/motion/{source}")
    ResponseEntity<FileSystemResource> motion(@PathVariable String source, HttpServletRequest request,
            @RequestParam(defaultValue = "false") boolean compatible) throws IOException {
        return serve(request, cache.motion(access.resolve(source, request), compatible, access::allowed));
    }

    @GetMapping("/metadata/{source}")
    Map<String, Object> metadata(@PathVariable String source, HttpServletRequest request) {
        var info = cache.inspect(access.resolve(source, request));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", info.type());
        result.put("bytes", info.bytes());
        result.put("motion", info.clip() != null || cache.paired(info));
        result.put("width", info.width());
        result.put("height", info.height());
        result.put("camera", info.camera());
        result.put("duration", info.duration());
        result.put("codec", info.codec());
        return result;
    }

    private ResponseEntity<FileSystemResource> serve(HttpServletRequest request, MediaFile file) throws IOException {
        request.setAttribute(Traffic.RELEASE, cache.retain(file));
        var resource = new FileSystemResource(file.path());
        var modified = Files.getLastModifiedTime(file.path());
        String tag = "W/\"" + modified.to(TimeUnit.NANOSECONDS) + "-" + resource.contentLength() + "\"";
        var control = access.mode() == Access.Mode.SIGNED ? CacheControl.noCache().cachePrivate()
                : CacheControl.maxAge(cache.policy().browserSeconds(), TimeUnit.SECONDS).cachePublic();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.type()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(control).eTag(tag).lastModified(modified.toMillis()).body(resource);
    }
}
