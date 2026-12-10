<script setup lang="ts">
withDefaults(
  defineProps<{
    readonly detail?: string;
    readonly title: string;
  }>(),
  { detail: "" }
);
</script>

<template>
  <section class="empty-state" aria-live="polite">
    <span class="empty-state__mark" aria-hidden="true" />
    <h2>{{ title }}</h2>
    <p v-if="detail">{{ detail }}</p>
  </section>
</template>

<style scoped>
.empty-state {
  align-items: flex-start;
  border-top: 1px solid var(--line);
  display: grid;
  gap: 0.6rem;
  max-width: 42rem;
  padding: 2rem 0;
}

.empty-state__mark {
  background: var(--accent);
  display: block;
  height: 0.22rem;
  width: 2.2rem;
}

h2 {
  font-family: var(--font-serif);
  font-size: 1.1rem;
  font-weight: 600;
  letter-spacing: -0.01em;
  margin: 0;
}

p { color: var(--text-secondary); font-size: var(--text-body); margin: 0; }
</style>
