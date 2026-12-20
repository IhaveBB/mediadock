# MediaDock

[简体中文](README.zh-CN.md) · [SDK](sdk/README.md)

Keep original HTTPS media links in Markdown and in your database. Rewrite the URL at render time. A single Java 21 process downloads each cold source once, then serves the original bytes from disk. Optional image conversions and embedded MP4 extraction share that same file.

## Run

Set the exact lowercase hostnames of public media origins. Use a dedicated media domain. URLs are visible in Base64URL form and cached indefinitely, so use public files only.

```sh
export MEDIA_HOSTS=images.example.org,video.example.org
export MEDIA_ADMIN_TOKEN="$(openssl rand -hex 32)"
docker compose up --build -d
```

Open http://127.0.0.1:8080/ and enter the token to inspect counters, warm URLs, evict entries and copy proxy links. An empty token disables administration. Use TLS at the reverse proxy. The console supports English and Simplified Chinese. APIs honor Accept-Language with English fallback and return stable error codes.

## API

Encode the absolute URL as unpadded Base64URL of UTF-8 bytes. Use the [SDK](sdk/README.md) or call the endpoints directly.

| Route | Behavior |
| --- | --- |
| GET /v1/file/{source} | Original with Range support. Optional w and h (1–8192), q (1–100), format (jpeg, png, webp). A single dimension preserves aspect ratio. |
| GET /v1/metadata/{source} | MIME, bytes, embedded motion flag, available JPEG dimensions and camera model |
| GET /v1/motion/{source} | Extract an appended MP4 from JPEG. NO_MOTION for static photos. Use the file route for paired MOV/MP4. |
| GET /admin/stats | Process counters for original cache hits and successful downloads |
| POST /admin/warmup or /admin/evict | Bearer token and JSON array of up to 100 URLs. Check each result code. |

## Storage and limits

The cache directory uses `<first two hex digits>/<next two>/<SHA-256 of URL>/`. Each entry contains `original`, optional `motion.mp4` and `image-*` derivatives. Temporary files are published by atomic rename. Query strings participate in the key. Replacing a file at the same URL requires eviction and a new fetch. Files persist until eviction or volume removal. Monitor disk space and set a quota on the volume. Use a single writer per volume. There is no cross-instance locking.

HTTPS port 443 only. Redirects are rejected. MEDIA_LIMIT defaults to 100MB per file. MEDIA_PARALLELISM defaults to 8 downloads. Failed downloads enter a short cooldown. Accepted originals include JPEG, PNG, GIF, WebP, AVIF, HEIC, MP4 and MOV. Transformations use FFmpeg on still JPEG, PNG and WebP; PNG is lossless. Browser playback depends on codec support.

## Development

Use Node 24, Java 21, Maven and FFmpeg with libwebp. Build in this order.

```sh
npm ci --prefix sdk
npm test --prefix sdk
npm ci --prefix console
npm run build --prefix console
mvn -f server/pom.xml verify
java -jar server/target/mediadock.jar
```

CI produces an npm tarball and a runnable JAR. To publish the SDK, configure npm trusted publishing for IhaveBB/mediadock, workflow `publish-npm.yml`, environment `npm`. Bootstrap the first package version with an authenticated maintainer account if needed. Push a matching tag such as `sdk-v0.1.1` for a new version.

MIT licensed.
