<script setup lang="ts">
const emit = defineEmits<{ retry: [] }>();
withDefaults(
  defineProps<{
    readonly canRetry?: boolean;
    readonly message: string;
  }>(),
  { canRetry: false }
);
</script>

<template>
  <section class="error-state" role="alert">
    <span class="error-state__label">加载失败</span>
    <p>{{ message }}</p>
    <button v-if="canRetry" type="button" @click="emit('retry')">重试</button>
  </section>
</template>

<style scoped>
.error-state { border-left: 2px solid var(--danger); color: var(--text-primary); padding: 0.1rem 0 0.1rem 1rem; }
.error-state__label { color: var(--danger); font-size: var(--text-body); font-weight: 600; }
p { font-size: var(--text-small); margin: 0.3rem 0 0; }
button { border: 1px solid var(--line-strong); border-radius: 4px; font-size: var(--text-small); margin-top: 0.7rem; min-height: 2rem; padding: 0 0.65rem; }
button:hover { background: var(--surface-hover); }
</style>
