<script setup>
import { computed } from "vue";
import { ArrowDownToLine, HardDrive, Files, Activity } from "@lucide/vue";
import { dashboard as data, t, size, time, page, locale } from "./state";
const trend = computed(() => data.value.traffic.trend);
const peak = computed(() => Math.max(1, ...trend.value.map((p) => p[1])));
const sent = computed(() => trend.value.reduce((sum, p) => sum + p[2], 0));
const stats = computed(() => data.value.stats);
const ratio = computed(() =>
  Math.round(
    (100 * stats.value.hits) /
      Math.max(1, stats.value.hits + stats.value.downloads),
  ),
);
const percent = computed(() =>
  Math.min(100, (100 * stats.value.used) / data.value.policy.capacity),
);
</script>
<template>
  <div class="cards">
    <section
      v-for="[label, value, icon] in [
        ['objects', stats.count, Files],
        ['ratio', ratio + '%', Activity],
        ['originBytes', size(stats.received), ArrowDownToLine],
        ['sent', size(sent), HardDrive],
      ]"
      :key="label"
    >
      <small><component :is="icon" />{{ t[label] }}</small
      ><b>{{ value }}</b>
    </section>
  </div>
  <div class="split">
    <section>
      <h2>{{ t.trend }}</h2>
      <div class="chart">
        <i
          v-for="p in trend"
          :key="p[0]"
          :title="time(p[0]) + ' · ' + p[1] + ' · ' + size(p[2])"
          :style="{ height: Math.max(1, (100 * p[1]) / peak) + '%' }"
        ></i>
      </div>
      <footer>
        <small>{{ time(trend[0][0]) }}</small
        ><small>{{ time(trend.at(-1)[0]) }}</small>
      </footer>
    </section>
    <section>
      <h2>{{ t.disk }}</h2>
      <b>{{ size(stats.used) }}</b
      ><progress :value="percent" max="100" />
      <footer>
        {{ t.limit }}<span>{{ size(data.policy.capacity) }}</span>
      </footer>
      <footer>
        {{ t.free }}<span>{{ size(stats.free) }}</span>
      </footer>
    </section>
  </div>
  <section>
    <header>
      <h2>{{ t.recent }}</h2>
      <button @click="page = 'library'">{{ t.library }} →</button>
    </header>
    <div class="row" v-for="item in data.resources.slice(0, 5)" :key="item.key">
      <span class="url">{{ item.url || item.key }}</span
      ><small>{{ size(item.bytes) }}</small
      ><small>{{ time(item.accessed) }}</small>
    </div>
    <p v-if="!stats.count">{{ t.empty }}</p>
  </section>
  <small
    >{{ t.stats }} · {{ t.hits }} {{ stats.hits.toLocaleString(locale) }} ·
    {{ t.downloads }} {{ stats.downloads.toLocaleString(locale) }}</small
  >
</template>
