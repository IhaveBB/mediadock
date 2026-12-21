<script setup>
import { computed, watch, onUnmounted } from "vue";
import {
  Layers,
  LayoutDashboard,
  Library,
  CloudDownload,
  ScrollText,
  Settings2,
  Sun,
  Moon,
  LogOut,
  RefreshCw,
  ArrowRight,
} from "@lucide/vue";
import {
  locale,
  dark,
  t,
  token,
  dashboard as data,
  page,
  run,
  pending,
  error,
  notice,
  refresh,
} from "./state";
import Overview from "./Overview.vue";
import Catalog from "./Catalog.vue";
import Jobs from "./Jobs.vue";
import Settings from "./Settings.vue";
import Logs from "./Logs.vue";

const pages = {
  overview: [LayoutDashboard, Overview],
  library: [Library, Catalog],
  tasks: [CloudDownload, Jobs],
  logs: [ScrollText, Logs],
  settings: [Settings2, Settings],
};
const working = computed(() =>
  Object.values(data.value?.jobs || {})
    .flat()
    .some((x) => ["QUEUED", "RUNNING"].includes(x.code)),
);
let timer;
watch(working, (active) => {
  clearInterval(timer);
  if (active)
    timer = setInterval(() => {
      if (!pending.value) refresh().catch(() => clearInterval(timer));
    }, 1600);
});
onUnmounted(() => clearInterval(timer));
function select(key) {
  page.value = key;
  error.value = notice.value = "";
}
function logout() {
  data.value = null;
  token.value = "";
  select("overview");
}
</script>

<template>
  <div class="shell" :class="{ login: !data }">
    <aside>
      <strong class="brand"><Layers />MediaDock</strong>
      <nav v-if="data">
        <button
          v-for="([icon], key) in pages"
          :key="key"
          :class="{ active: page === key }"
          @click="select(key)"
        >
          <component :is="icon" />{{ t[key] }}
        </button>
      </nav>
      <div class="tools">
        <button :aria-label="t.theme" @click="dark = !dark">
          <Sun v-if="dark" /><Moon v-else />
        </button>
        <select v-model="locale" :aria-label="t.language">
          <option value="zh">简体中文</option>
          <option value="en">English</option>
        </select>
        <button v-if="data" :aria-label="t.logout" @click="logout">
          <LogOut />
        </button>
      </div>
    </aside>
    <main>
      <form class="signin" v-if="!data" @submit.prevent="run()">
        <Layers class="emblem" />
        <h1>{{ t.title }}</h1>
        <label
          >{{ t.token
          }}<input
            v-model.trim="token"
            type="password"
            autocomplete="current-password"
            required
        /></label>
        <button class="primary" :disabled="pending">
          {{ pending ? t.working : t.connect }}<ArrowRight />
        </button>
      </form>
      <template v-else>
        <header>
          <h1>{{ t[page] }}</h1>
          <button @click="run()" :disabled="pending">
            <RefreshCw />{{ t.reload }}
          </button>
        </header>
        <component :is="pages[page][1]" />
      </template>
      <button
        class="toast"
        v-if="error || notice"
        role="status"
        @click="error = notice = ''"
      >
        {{ error || notice }} ×
      </button>
    </main>
  </div>
</template>
