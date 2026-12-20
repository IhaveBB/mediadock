export interface Options {
  endpoint: string;
  origins: readonly string[];
}
export interface Transform {
  width?: number;
  height?: number;
  quality?: number;
  format?: "jpeg" | "png" | "webp";
}

export function createMediaDock(options: Options) {
  const endpoint = new URL(options.endpoint);
  const base = endpoint.href.replace(/\/$/, "");
  const origins = new Set(
    options.origins.map((value) => new URL(value).origin),
  );

  function proxy(kind: string, source: string, transform: Transform = {}) {
    let url: URL;
    try {
      url = new URL(source);
    } catch {
      return source;
    }
    if (
      url.protocol !== "https:" ||
      url.port ||
      url.username ||
      url.password ||
      !origins.has(url.origin) ||
      url.href.startsWith(base + "/v1/")
    )
      return source;
    url.hash = "";
    const encoded = btoa(url.href)
      .replaceAll("+", "-")
      .replaceAll("/", "_")
      .replace(/=+$/, "");
    const result = new URL(base + "/v1/" + kind + "/" + encoded);
    const { width: w, height: h, quality: q, format } = transform;
    for (const [key, value] of Object.entries({ w, h, q, format })) {
      if (value !== undefined) result.searchParams.set(key, String(value));
    }
    return result.href;
  }

  return {
    url: (src: string, options?: Transform) => proxy("file", src, options),
    metadata: (src: string) => proxy("metadata", src),
    motion: (src: string, pairedVideo?: string) =>
      pairedVideo ? proxy("file", pairedVideo) : proxy("motion", src),
  };
}

export type MediaDock = ReturnType<typeof createMediaDock>;
