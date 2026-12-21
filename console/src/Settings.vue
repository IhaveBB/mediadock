<script setup>
import { ref } from "vue";
import { dashboard, t, request, run, refresh, notice, pending } from "./state";
const policy = dashboard.value.policy;
const fields = ref({
  ...policy,
  capacity: policy.capacity / 1048576,
  reserve: policy.reserve / 1048576,
});
const hosts = ref(policy.hosts.join("\n"));
function save() {
  const p = fields.value;
  if (
    (p.capacity * 1048576 < dashboard.value.stats.used ||
      p.reserve * 1048576 > dashboard.value.stats.free ||
      p.ttlDays !== policy.ttlDays) &&
    !confirm(t.value.trim)
  )
    return;
  run(async () => {
    await request("policy", {
      ...p,
      capacity: p.capacity * 1048576,
      reserve: p.reserve * 1048576,
      hosts: hosts.value
        .toLowerCase()
        .split(/[\s,]+/)
        .filter(Boolean),
    });
    await refresh();
    notice.value = t.value.success;
  });
}
</script>
<template>
  <form @submit.prevent="save">
    <section>
      <h2>{{ t.sources }} · {{ dashboard.mode }}</h2>
      <label v-if="dashboard.mode === 'ALLOWLIST'"
        >{{ t.domains
        }}<textarea v-model="hosts" rows="4" placeholder="images.example.com" />
      </label>
      <p>{{ t.modeHelp }}</p>
    </section>
    <section>
      <h2>{{ t.settings }}</h2>
      <div class="fields">
        <label
          v-for="key in ['capacity', 'reserve', 'ttlDays', 'browserSeconds']"
          :key="key"
          >{{ t[key]
          }}<input
            type="number"
            step="1"
            :min="key === 'capacity' ? 1 : 0"
            required
            v-model.number="fields[key]"
        /></label>
      </div>
      <footer>
        <small>{{ t.ttlHelp }}</small
        ><button class="primary" :disabled="pending">{{ t.save }}</button>
      </footer>
    </section>
  </form>
</template>
