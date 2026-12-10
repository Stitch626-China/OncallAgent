<script setup lang="ts">
import AppEmptyState from "../components/AppEmptyState.vue";

defineProps<{
  readonly description: string;
  readonly eyebrow: string;
  readonly title: string;
}>();
</script>

<template>
  <section class="placeholder-view" :aria-labelledby="`${title}-heading`">
    <p>{{ eyebrow }}</p>
    <h2 :id="`${title}-heading`">{{ title }}</h2>
    <AppEmptyState :title="description" />
  </section>
</template>

<style scoped>
.placeholder-view { padding: 2rem; }
.placeholder-view > p { color: var(--text-tertiary); font-size: var(--text-small); margin: 0 0 0.5rem; }
.placeholder-view > h2 { font-family: var(--font-serif); font-size: var(--text-display); font-weight: 600; letter-spacing: -0.02em; margin: 0 0 2rem; }
</style>
