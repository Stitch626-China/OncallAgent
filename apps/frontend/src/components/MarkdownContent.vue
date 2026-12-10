<script setup lang="ts">
import DOMPurify from "dompurify";
import { Marked } from "marked";
import { computed } from "vue";

const props = withDefaults(defineProps<{
  readonly content: string;
  readonly mode?: "compact" | "report";
}>(), { mode: "compact" });
const parser = new Marked({ breaks: true, gfm: true });
parser.use({ renderer: { html: () => "" } });

const stripHeadingEmoji = (markdown: string) =>
  markdown.replace(/^(#{1,6})\s+(?:[\p{Extended_Pictographic}\uFE0F\u200D]+\s*)+/gmu, "$1 ");

const renderedContent = computed(() =>
  DOMPurify.sanitize(
    parser.parse(props.mode === "report" ? stripHeadingEmoji(props.content) : props.content) as string,
    { USE_PROFILES: { html: true } }
  )
);
</script>

<template>
  <div :class="['markdown-content', `markdown-content--${props.mode}`]" v-html="renderedContent" />
</template>

<style scoped>
.markdown-content :deep(*:first-child) { margin-top: 0; }
.markdown-content :deep(*:last-child) { margin-bottom: 0; }
.markdown-content :deep(p), .markdown-content :deep(ul), .markdown-content :deep(ol), .markdown-content :deep(pre) { margin: 0.7rem 0; }
.markdown-content :deep(h1), .markdown-content :deep(h2), .markdown-content :deep(h3) { font-family: var(--font-serif); font-size: var(--text-title); font-weight: 600; line-height: 1.5; margin: 1rem 0 0.5rem; }
.markdown-content :deep(ul), .markdown-content :deep(ol) { padding-left: 1.3rem; }
.markdown-content :deep(code) { background: var(--accent-soft); border-radius: 3px; color: var(--accent-strong); font-size: 0.9em; padding: 0.08rem 0.25rem; }
.markdown-content :deep(pre) { background: var(--rail); border-radius: var(--radius-md); color: #e4ece5; overflow-x: auto; padding: 0.9rem; }
.markdown-content :deep(pre code) { background: transparent; color: inherit; padding: 0; }
.markdown-content :deep(a) { color: var(--accent-strong); }
.markdown-content--compact { font-size: var(--text-body); line-height: 1.85; overflow-wrap: anywhere; }
.markdown-content--compact :deep(table) { border-collapse: collapse; display: block; font-size: var(--text-small); margin: 1rem 0; max-width: 100%; overflow-x: auto; }
.markdown-content--compact :deep(th), .markdown-content--compact :deep(td) { border: 1px solid var(--line); padding: 0.5rem 0.75rem; text-align: left; }
.markdown-content--compact :deep(th) { background: var(--surface); font-weight: 600; }
.markdown-content--compact :deep(blockquote) { border-left: 2px solid var(--accent-border); color: var(--text-secondary); margin: 1rem 0; padding-left: 1rem; }
.markdown-content--report { color: var(--text-primary); font-size: var(--text-body); line-height: 1.85; min-width: 0; overflow-wrap: anywhere; word-break: break-word; }
.markdown-content--report :deep(h1) { border-bottom: 1px solid var(--line-strong); font-family: var(--font-serif); font-size: 1.5rem; font-weight: 600; letter-spacing: -0.01em; line-height: 1.4; margin: 0 0 1.3rem; padding-bottom: 0.75rem; }
.markdown-content--report :deep(h1:first-child) { display: none; }
.markdown-content--report :deep(h2) { color: var(--text-primary); font-family: var(--font-serif); font-size: 1.15rem; font-weight: 600; line-height: 1.5; margin: 1.8rem 0 0.75rem; }
.markdown-content--report :deep(h3) { color: var(--text-secondary); font-family: var(--font-serif); font-size: 1rem; font-weight: 600; line-height: 1.55; margin: 1.25rem 0 0.5rem; }
.markdown-content--report :deep(p), .markdown-content--report :deep(ul), .markdown-content--report :deep(ol) { margin: 0.6rem 0; }
.markdown-content--report :deep(hr) { border: 0; border-top: 1px solid var(--line); margin: 1.6rem 0; }
.markdown-content--report :deep(strong) { color: var(--text-primary); font-weight: 600; }
.markdown-content--report :deep(table) { border-collapse: collapse; display: block; font-size: var(--text-small); margin: 1rem 0 1.4rem; max-width: 100%; overflow-x: auto; width: 100%; }
.markdown-content--report :deep(th), .markdown-content--report :deep(td) { border: 1px solid var(--line); min-width: 7rem; padding: 0.55rem 0.7rem; text-align: left; vertical-align: top; }
.markdown-content--report :deep(th) { background: var(--surface-inset); color: var(--text-secondary); font-weight: 600; white-space: nowrap; }
.markdown-content--report :deep(tr:nth-child(even) td) { background: var(--surface); }
.markdown-content--report :deep(blockquote) { border-left: 2px solid var(--accent-border); color: var(--text-secondary); margin: 1rem 0; padding: 0.2rem 0 0.2rem 0.9rem; }
@media (max-width: 560px) { .markdown-content--report :deep(h1) { font-size: 1.3rem; } .markdown-content--report :deep(h2) { font-size: 1.05rem; } }
</style>
