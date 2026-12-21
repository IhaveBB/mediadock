<script setup>
import { dashboard, t, size, time } from "./state";
</script>
<template>
  <section>
    <h2>{{ t.logs }}</h2>
    <div class="row" v-for="(item, i) in dashboard.traffic.events" :key="i">
      <small>{{ time(item.time) }}</small
      ><code>/v1/{{ item.operation }}</code
      ><strong>{{ item.status }}</strong
      ><small>{{ item.millis }} ms</small><small>{{ size(item.bytes) }}</small>
    </div>
    <p v-if="!dashboard.traffic.events.length">{{ t.empty }}</p>
  </section>
</template>
