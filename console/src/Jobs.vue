<script setup>
import { ref, computed } from "vue";
import { t, dashboard, request, run, refresh, pending } from "./state";
const input = ref("");
const lines = computed(() =>
  input.value
    .split(/\r?\n/)
    .map((s) => s.trim())
    .filter(Boolean),
);
function submit() {
  run(async () => {
    await request("jobs", lines.value);
    input.value = "";
    await refresh();
  });
}
const done = (items) =>
  items.filter((i) => !["QUEUED", "RUNNING"].includes(i.code)).length;
</script>
<template>
  <section>
    <form @submit.prevent="submit">
      <label
        >{{ t.urls }}<textarea v-model="input" :placeholder="t.hint" rows="5" />
      </label>
      <footer>
        <span>{{ lines.length }} / 100</span
        ><button
          class="primary"
          :disabled="pending || !lines.length || lines.length > 100"
        >
          {{ t.warmup }}
        </button>
      </footer>
    </form>
  </section>
  <section
    v-for="[id, items] in Object.entries(dashboard.jobs).reverse()"
    :key="id"
  >
    <details open>
      <summary>{{ t.warmup }} · {{ done(items) }} / {{ items.length }}</summary>
      <progress :value="done(items)" :max="items.length" />
      <div class="row" v-for="item in items" :key="item.url">
        <span class="url">{{ item.url }}</span
        ><small>{{ t[item.code] || item.code }}</small>
      </div>
    </details>
  </section>
</template>
