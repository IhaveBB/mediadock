/** Keep the signing secret exclusively in server-side code. */
export async function signMediaUrl(
  link: string,
  secret: string,
  lifetime = 3600,
) {
  const url = new URL(link);
  const encoder = new TextEncoder();
  if (
    !/^\/v1\/(file|motion|metadata)\/[\w-]+$/.test(url.pathname) ||
    encoder.encode(secret).length < 32 ||
    !Number.isSafeInteger(lifetime) ||
    lifetime <= 0
  ) {
    throw new TypeError("INVALID_SIGNATURE_OPTIONS");
  }
  url.searchParams.delete("sig");
  url.searchParams.set("exp", String(Math.floor(Date.now() / 1000) + lifetime));
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const bytes = await crypto.subtle.sign(
    "HMAC",
    key,
    encoder.encode(url.pathname + url.search),
  );
  url.searchParams.append(
    "sig",
    Array.from(new Uint8Array(bytes), (b) =>
      b.toString(16).padStart(2, "0"),
    ).join(""),
  );
  return url.href;
}
