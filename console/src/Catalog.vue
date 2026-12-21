<script setup>
import { computed, ref } from "vue";
import { Copy, Trash2, ScanLine, Eye, Scissors } from "@lucide/vue";
import {
  dashboard as data,
  request,
  run,
  refresh,
  size,
  time,
  t,
  notice,
} from "./state";
const query = ref(""),
  kind = ref("all"),
  preview = ref(null);
const visible = ref(40);
const rows = computed(() =>
  data.value.resources.filter((item) => {
    const group = kind.value;
    return (
      (group === "all" ||
        item.type.startsWith(group + "/") ||
        (group === "derived" && item.derived) ||
        (group === "motion" && (item.motion || item.pair))) &&
      (item.url + " " + item.key)
        .toLowerCase()
        .includes(query.value.toLowerCase())
    );
  }),
);
function manage(item, action) {
  if (
    action !== "verify" &&
    !confirm(t.value[action === "delete" ? "confirm" : "pruneConfirm"])
  )
    return;
  run(async () => {
    const ok = await request("entries/" + item.key + "/" + action, {});
    notice.value = ok ? t.value.success : t.value.corrupt;
    await refresh();
  });
}
function link(item, copy, play = false) {
  run(async () => {
    const { url } = await request("link", {
      url: item.url,
      kind: play ? "play" : "file",
    });
    if (copy) {
      await navigator.clipboard.writeText(location.origin + url);
      notice.value = t.value.copied;
    } else preview.value = { ...item, src: url, play };
  });
}
</script>
<template>
  <section>
    <header>
      <input v-model="query" type="search" :placeholder="t.search" /><select
        v-model="kind"
      >
        <option
          v-for="key in ['all', 'image', 'video', 'motion', 'derived']"
          :key="key"
          :value="key"
        >
          {{ t[key] }}
        </option>
      </select>
    </header>
    <article v-for="item in rows.slice(0, visible)" :key="item.key">
      <div class="url">
        {{ item.url || item.key
        }}<small
          >{{ item.type }} · {{ size(item.bytes) }} · {{ t.derived }}
          {{ size(item.derived) }} · {{ time(item.accessed) }}</small
        >
      </div>
      <div class="tools">
        <button
          :title="t.preview"
          :disabled="!item.url"
          @click="link(item, false)"
        >
          <Eye />
        </button>
        <button :title="t.copy" :disabled="!item.url" @click="link(item, true)">
          <Copy />
        </button>
        <button :title="t.verify" @click="manage(item, 'verify')">
          <ScanLine />
        </button>
        <button
          :title="t.prune"
          :disabled="!item.derived"
          @click="manage(item, 'prune')"
        >
          <Scissors />
        </button>
        <button :title="t.evict" @click="manage(item, 'delete')">
          <Trash2 />
        </button>
      </div>
    </article>
    <button v-if="rows.length > visible" @click="visible += 40">
      {{ t.more }}
    </button>
    <p v-if="!rows.length">{{ t.empty }}</p>
  </section>
  <div class="overlay" v-if="preview" @click.self="preview = null">
    <section>
      <button @click="preview = null">{{ t.close }}</button>
      <button
        v-if="
          !preview.play &&
          (preview.motion || preview.pair || preview.type.startsWith('video'))
        "
        @click="link(preview, false, true)"
      >
        {{ t.play }}
      </button>
      <video
        v-if="preview.play || preview.type.startsWith('video')"
        controls
        :src="preview.src"
      ></video>
      <img v-else :src="preview.src" :alt="preview.type" />
    </section>
  </div>
</template>
