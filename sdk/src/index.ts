export interface Options {
  endpoint: string;
  origins?: readonly string[];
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
    options.origins?.map((value) => new URL(value).origin),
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
      (options.origins && !origins.has(url.origin)) ||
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

  // URL tokens may contain commas (data URLs and transformation query strings).
  function srcset(value: string, options?: Transform) {
    let result = "";
    let cursor = 0;
    while (cursor < value.length) {
      const start = cursor;
      while (cursor < value.length && /[\s,]/.test(value[cursor])) cursor++;
      result += value.slice(start, cursor);
      const token = cursor;
      while (cursor < value.length && !/\s/.test(value[cursor])) cursor++;
      const raw = value.slice(token, cursor);
      const url = raw.replace(/,+$/, "");
      result += proxy("file", url, options) + raw.slice(url.length);
      if (raw.endsWith(",")) continue;
      const end = value.indexOf(",", cursor);
      if (end < 0) return result + value.slice(cursor);
      result += value.slice(cursor, end + 1);
      cursor = end + 1;
    }
    return result;
  }

  return {
    srcset,
    url: (src: string, options?: Transform) => proxy("file", src, options),
    playback: (src: string, pairedVideo?: string) => {
      const target = pairedVideo || src;
      const link = proxy("motion", target);
      return link === target ? target : link + "?compatible=true";
    },
    metadata: (src: string) => proxy("metadata", src),
    motion: (src: string, pairedVideo?: string) =>
      pairedVideo ? proxy("file", pairedVideo) : proxy("motion", src),
  };
}

export type MediaDock = ReturnType<typeof createMediaDock>;
