# MediaDock

[简体中文](README.zh-CN.md) · [SDK](sdk/README.md)

Keep original HTTPS media links in Markdown and in your database. Rewrite the URL at render time. A single Java 21 process downloads each cold source once, then serves the original bytes from disk. Optional image conversions and embedded MP4 extraction share that same file.

## Run

Set the exact lowercase hostnames of public media origins. Use a dedicated media domain. URLs are visible in Base64URL form and cached on local disk, so use public files only.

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
| GET /v1/motion/{source} | Extract an appended MP4 from JPEG or HEIF. NO_MOTION for static photos. Use the file route for paired MOV/MP4. |
| GET /admin/stats | Process counters for original cache hits and successful downloads |
| POST /admin/warmup or /admin/evict | Bearer token and JSON array of up to 100 URLs. Check each result code. |

## Storage and limits

The cache directory uses `<first two hex digits>/<next two>/<SHA-256 of URL>/`. Each entry contains `original`, optional `motion.mp4` and `image-*` derivatives. Temporary files are published by atomic rename. Query strings participate in the key. Replacing a file at the same URL requires eviction and a new fetch. The default storage budget is 10 GiB with 2 GiB of free space reserved. The index is rebuilt on startup. Use a single writer per volume. There is no cross-instance locking.

HTTPS port 443 only. Redirects are rejected. MEDIA_LIMIT defaults to 100MB per file. MEDIA_PARALLELISM defaults to 8 downloads. Failed downloads enter a short cooldown. Accepted originals include JPEG, PNG, GIF, WebP, AVIF, HEIC, MP4 and MOV. Transformations use FFmpeg on still JPEG, PNG and WebP; PNG is lossless. Browser playback depends on codec support.

## Operations

- The console stores policy changes in `/data/policy.json`. Saved hosts override MEDIA_HOSTS. Idle expiry defaults to disabled. The minute sweep reclaims derivatives first, then least recently used entries. Capacity and free space are checked at publication. Leave headroom for concurrent temporary files. Old entries can only recover their source URL on the next request.
- Use MEDIA_MODE=ALLOWLIST (default), SIGNED (set MEDIA_SIGNING_KEY to at least 32 random bytes), or PUBLIC (any public HTTPS origin). Keep signing keys server-side. Set external rate and storage limits before opening a public proxy. Signed requests cover the complete path, options and expiry. Forward the raw path and query unchanged.
- POST /admin/jobs with a JSON URL array starts a background warmup. GET /admin/dashboard includes queue status, recent requests, policy, resources and hourly counters. Counters and jobs reset on restart. POST /admin/entries/{key}/verify compares SHA-256, establishing a baseline on legacy files. Use prune for derivatives or delete to evict the entry.
- Inspect both the still image and MOV using metadata or batch warmup to match Apple content identifiers. A standalone still cannot recover a missing MOV. JPEG and HEIF motion extraction checks Google XMP offsets then verifies the embedded MP4. Use /v1/motion/{source}?compatible=true to cache an H.264/AAC version. The original is never re-encoded on a plain file request.
- A server tag such as `v0.2.0` publishes amd64 and arm64 images to GHCR. Set the registry environment variable DOCKERHUB_USERNAME and secret DOCKERHUB_TOKEN for Docker Hub too. Check package visibility before anonymous pulls. Set MEDIA_IMAGE to the chosen published tag and run `docker compose pull` followed by `docker compose up -d --no-build`. Keep the data mount. For an unpublished checkout use `docker compose build` then `docker compose up -d --pull never`.

## Development

Use Node 24, Java 21, Maven, ExifTool and FFmpeg with libwebp and libx264. Build in this order.

```sh
npm ci --prefix sdk
npm test --prefix sdk
npm ci --prefix console
npm run build --prefix console
mvn -f server/pom.xml verify
java -jar server/target/mediadock.jar
```

CI produces an npm tarball and a runnable JAR. To publish the SDK, configure npm trusted publishing for IhaveBB/mediadock, workflow `publish-npm.yml`, environment `npm`. For the first release use npm stage publish from an authenticated maintainer account and approve on npm with 2FA. For subsequent releases grant stage-only access to the workflow. Restrict the npm and registry environments to sdk-v* and v* tags respectively. Push a matching tag such as `sdk-v0.2.1` for a new version.

MIT licensed.
