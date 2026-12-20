<script setup>
import { computed, ref, watchEffect } from "vue";
import { createMediaDock } from "mediadock";
import messages from "./messages.js";

const lang = ref(navigator.language.startsWith("zh") ? "zh" : "en");
const t = computed(() => messages[lang.value]);
watchEffect(() => (document.documentElement.lang = lang.value));
const token = ref("");
const stats = ref(null);
const urls = ref("");
const busy = ref(false);
const error = ref("");
const results = ref([]);
const copied = ref("");
const lines = computed(() =>
  urls.value
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean),
);

async function request(action, body) {
  const response = await fetch("/admin/" + action, {
    method: body ? "POST" : "GET",
    headers: {
      Authorization: "Bearer " + token.value,
      "Accept-Language": lang.value,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(body),
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.message || t.value.error);
  return data;
}

async function run(action) {
  if (action === "evict" && !window.confirm(t.value.confirm)) return;
  busy.value = true;
  error.value = "";
  copied.value = "";
  try {
    if (action !== "stats") {
      results.value = await request(action, lines.value);
    }
    stats.value = await request("stats");
  } catch (e) {
    error.value =
      e instanceof TypeError || e instanceof SyntaxError
        ? t.value.error
        : e.message;
  } finally {
    busy.value = false;
  }
}

function proxy(url) {
  return createMediaDock({ endpoint: location.origin, origins: [url] }).url(
    url,
  );
}
async function copy(url) {
  try {
    await navigator.clipboard.writeText(proxy(url));
    copied.value = url;
  } catch {
    error.value = t.value.denied;
  }
}
</script>

<template>
  <header>
    <strong><span class="mark" aria-hidden="true"></span>MediaDock</strong>
    <select
      v-model="lang"
      :aria-label="t.language"
      :disabled="busy"
      @change="
        error = '';
        results = [];
      "
    >
      <option value="en">English</option>
      <option value="zh">简体中文</option>
    </select>
  </header>
  <main>
    <h1>{{ t.title }}</h1>
    <form @submit.prevent="run('stats')">
      <input
        type="password"
        autocomplete="off"
        :aria-label="t.token"
        :placeholder="t.token"
        v-model.trim="token"
        :disabled="busy"
        @input="
          stats = null;
          results = [];
        "
      />
      <button :disabled="busy || !token">
        {{ stats ? t.reload : t.connect }}
      </button>
    </form>
    <p role="alert" v-if="error">{{ error }}</p>
    <template v-if="stats">
      <section>
        <small>{{ t.stats }}</small>
        <div class="numbers">
          <div v-for="key in ['downloads', 'hits']" :key="key">
            <b>{{ stats[key].toLocaleString(lang) }}</b>{{ t[key] }}
          </div>
        </div>
      </section>
      <label for="sources">{{ t.urls }}</label>
      <textarea
        id="sources"
        v-model="urls"
        :placeholder="t.hint"
        rows="6"
        :disabled="busy"
      ></textarea>
      <footer>
        <button
          v-for="action in ['warmup', 'evict']"
          :key="action"
          :disabled="busy || !lines.length || lines.length > 100"
          @click="run(action)"
        >
          {{ t[action] }}
        </button>
        <span role="status">{{
          busy ? t.working : lines.length + " / 100"
        }}</span>
      </footer>
      <article v-for="item in results" :key="item.url">
        <div>
          {{ item.url }}<small>{{ item.message || t.success }}</small>
        </div>
        <button
          v-if="item.code === 'OK'"
          :title="proxy(item.url)"
          @click="copy(item.url)"
        >
          {{ copied === item.url ? t.copied : t.copy }}
        </button>
      </article>
    </template>
  </main>
</template>
