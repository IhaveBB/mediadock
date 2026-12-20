import test from "node:test";
import assert from "node:assert/strict";
import { createMediaDock } from "mediadock";
import { createMediaImage as vue } from "mediadock/vue";
import { createMediaImage as react } from "mediadock/react";
import { rehypeMediaDock } from "mediadock/markdown";
import { renderToString } from "vue/server-renderer";
import { h } from "vue";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

const media = createMediaDock({
  endpoint: "https://media.example",
  origins: ["https://img.example"],
});
const src = "https://img.example/天津.jpg?foo=a+b&v=4#part";
const url = media.url(src);
test("encoded URL retains query and has no transformations by default", () => {
  assert.equal(
    Buffer.from(url.split("/").pop(), "base64url").toString(),
    new URL(src).href.split("#")[0],
  );
  assert.equal(media.url(src, { width: 300 }), url + "?w=300");
  assert.equal(media.motion(src, src), url);
  for (const value of [
    url,
    "/a.jpg",
    "blob:foo",
    "data:,",
    "https://other.example/",
  ])
    assert.equal(media.url(value), value);
});
test("SSR resolves the origin before rendering", async () => {
  for (const html of [
    await renderToString(h(vue(media), { src })),
    renderToStaticMarkup(createElement(react(media), { src })),
  ]) {
    assert.ok(html.includes(url));
    assert.ok(!html.includes("img.example"));
  }
});
test("only rendered images change", () => {
  const image = { tagName: "img", properties: { src } };
  const code = structuredClone(image);
  rehypeMediaDock(media)({
    children: [image, { tagName: "pre", children: [code] }],
  });
  assert.equal(image.properties.src, url);
  assert.equal(code.properties.src, src);
});
