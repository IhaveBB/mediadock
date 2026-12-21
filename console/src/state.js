import { ref, computed, watchEffect } from "vue";
import messages from "./messages.js";

export const locale = ref(
  localStorage.language || (navigator.language.startsWith("zh") ? "zh" : "en"),
);
export const dark = ref(
  localStorage.theme
    ? localStorage.theme === "dark"
    : matchMedia("(prefers-color-scheme:dark)").matches,
);
export const t = computed(() => messages[locale.value]);
export const token = ref("");
export const dashboard = ref(null);
export const pending = ref(false);
export const notice = ref("");
export const error = ref("");
export const page = ref("overview");
watchEffect(() => {
  document.documentElement.lang = localStorage.language = locale.value;
  document.documentElement.dataset.theme = localStorage.theme = dark.value
    ? "dark"
    : "light";
});

export function size(bytes) {
  const unit = Math.min(
    4,
    Math.floor(Math.log(Math.max(1, bytes)) / Math.log(1024)),
  );
  return (
    (bytes / 1024 ** unit).toLocaleString(locale.value, {
      maximumFractionDigits: 1,
    }) +
    " " +
    ["B", "KiB", "MiB", "GiB", "TiB"][unit]
  );
}
export const time = (value) =>
  new Date(value).toLocaleString(locale.value, {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
export async function request(path, body) {
  const response = await fetch("/admin/" + path, {
    method: body === undefined ? "GET" : "POST",
    headers: {
      Authorization: "Bearer " + token.value,
      "Content-Type": "application/json",
      "Accept-Language": locale.value,
    },
    cache: "no-store",
    body: JSON.stringify(body),
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.message || t.value.error);
  return data;
}
export async function refresh() {
  const current = token.value;
  const result = await request("dashboard");
  if (current === token.value) dashboard.value = result;
}
export async function run(task = refresh) {
  if (pending.value) return;
  error.value = notice.value = "";
  pending.value = true;
  try {
    await task();
  } catch (e) {
    error.value =
      e instanceof TypeError || e instanceof SyntaxError
        ? t.value.error
        : e.message;
  } finally {
    pending.value = false;
  }
}
