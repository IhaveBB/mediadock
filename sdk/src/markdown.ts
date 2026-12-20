import type { MediaDock } from "./index.js";

interface Element {
  tagName?: string;
  properties?: Record<string, unknown>;
  children?: Element[];
}

// Run on the HTML syntax tree after Markdown references have been resolved.
export function rehypeMediaDock(media: MediaDock) {
  return function transform(node: Element) {
    if (node.tagName === "code" || node.tagName === "pre") return;
    if (node.tagName === "img" && typeof node.properties?.src === "string") {
      node.properties.src = media.url(node.properties.src);
    }
    if (
      (node.tagName === "img" || node.tagName === "source") &&
      typeof node.properties?.srcSet === "string"
    ) {
      node.properties.srcSet = media.srcset(node.properties.srcSet);
    }
    node.children?.forEach(transform);
  };
}
