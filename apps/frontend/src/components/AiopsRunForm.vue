<script setup lang="ts">
import { Play, Square } from "lucide-vue-next";
import { ref } from "vue";

const emit = defineEmits<{ cancel: []; run: [query: string, alert: Record<string, unknown> | undefined] }>();
defineProps<{ readonly disabled: boolean; readonly isRunning: boolean }>();

const query = ref("");
const alertText = ref("");
const validationMessage = ref<string | null>(null);

function submit(): void {
  const trimmedQuery = query.value.trim();
  if (trimmedQuery.length === 0) {
    validationMessage.value = "请描述需要排查的运行信号。";
    return;
  }
  let alert: Record<string, unknown> | undefined;
  if (alertText.value.trim().length > 0) {
    try {
      const parsed: unknown = JSON.parse(alertText.value);
      if (parsed === null || Array.isArray(parsed) || typeof parsed !== "object") {
        throw new Error();
      }
      alert = parsed as Record<string, unknown>;
    } catch {
      validationMessage.value = "告警上下文必须是有效的 JSON 对象。";
      return;
    }
  }
  validationMessage.value = null;
  emit("run", trimmedQuery, alert);
}
</script>

<template>
  <form class="aiops-run-form" @submit.prevent="submit">
    <div class="aiops-run-form__header"><div><h2>开始一次诊断</h2></div><span v-if="isRunning" role="status">诊断执行中</span></div>
    <label>诊断问题<textarea v-model="query" :disabled="disabled || isRunning" aria-label="诊断问题" placeholder="例如：排查结算服务 API 延迟升高" rows="3" /></label>
    <details class="aiops-run-form__context"><summary>附加告警上下文<span>可选</span></summary><label><span class="sr-only">告警上下文</span><textarea v-model="alertText" :disabled="disabled || isRunning" aria-label="告警上下文" placeholder='{"service":"checkout","severity":"high"}' rows="3" /></label></details>
    <p v-if="validationMessage" class="aiops-run-form__error" role="alert">{{ validationMessage }}</p>
    <div class="aiops-run-form__commands"><button :disabled="disabled || isRunning" type="submit"><Play :size="16" aria-hidden="true" />{{ isRunning ? "诊断执行中" : "开始诊断" }}</button><button v-if="isRunning" class="aiops-run-form__cancel" type="button" @click="emit('cancel')"><Square :size="14" aria-hidden="true" />取消任务</button></div>
  </form>
</template>

<style scoped>
.aiops-run-form { background: var(--surface-raised); border-bottom: 1px solid var(--line); display: grid; gap: 0.85rem; padding: 1.1rem; }
.aiops-run-form__header { align-items: center; display: flex; gap: 1rem; justify-content: space-between; }
h2 { font-family: var(--font-serif); font-size: var(--text-title); font-weight: 600; margin: 0; }
.aiops-run-form__header span { color: var(--accent-strong); font-size: var(--text-small); font-weight: 600; }
label { color: var(--text-secondary); display: grid; font-size: var(--text-small); font-weight: 600; gap: 0.35rem; }
label > span { color: var(--text-tertiary); font-weight: 400; }
textarea { background: var(--surface); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--text-primary); font-size: var(--text-body); line-height: 1.6; padding: 0.6rem; resize: vertical; }
textarea:focus { border-color: var(--accent); outline: 3px solid var(--accent-focus); }
button { align-items: center; background: var(--accent); border-radius: var(--radius-sm); color: #f5f9f2; display: inline-flex; font-size: var(--text-small); font-weight: 600; gap: 0.4rem; justify-self: start; min-height: 2.45rem; padding: 0 0.8rem; }
button:hover:not(:disabled) { background: var(--accent-strong); }
button:disabled { cursor: not-allowed; opacity: 0.6; }
.aiops-run-form__commands { display: flex; gap: 0.5rem; flex-wrap: wrap; }.aiops-run-form__cancel { background: transparent; border: 1px solid var(--line-strong); color: var(--status-danger-text); }.aiops-run-form__cancel:hover:not(:disabled) { background: var(--status-danger-bg); }
.aiops-run-form__error { color: var(--danger); font-size: var(--text-small); margin: 0; }
.aiops-run-form__context { border: 1px solid var(--line); border-radius: var(--radius-sm); padding: 0.55rem; }.aiops-run-form__context summary { align-items: center; color: var(--text-secondary); cursor: pointer; display: flex; font-size: var(--text-small); justify-content: space-between; }.aiops-run-form__context summary span { color: var(--text-tertiary); font-size: var(--text-small); }.aiops-run-form__context textarea { margin-top: 0.6rem; width: 100%; }.aiops-run-form__commands > button:first-child { justify-content: center; width: 100%; }
</style>
