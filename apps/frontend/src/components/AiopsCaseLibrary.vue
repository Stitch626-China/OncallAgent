<script setup lang="ts">
import { BookOpenCheck, FolderOpen } from "lucide-vue-next";

import type { AiopsDiagnosticCase } from "@agent-java/api-contracts";

defineEmits<{ select: [taskId: string]; "open-document": [documentId: string]; "toggle-archived": [] }>();
defineProps<{ readonly cases: readonly AiopsDiagnosticCase[]; readonly showArchived?: boolean }>();

function caseSummary(summary: string): string {
  const plainText = summary
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[`*_>|-]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  return plainText.length > 180 ? `${plainText.slice(0, 177)}...` : plainText;
}
</script>

<template>
  <section class="aiops-case-library" aria-label="诊断案例库">
    <header><div><h3>案例库</h3><p>成功诊断沉淀的结构化案例</p></div><div class="aiops-case-library__actions"><button type="button" class="aiops-case-library__filter" :aria-pressed="showArchived" @click="$emit('toggle-archived')">{{ showArchived ? "隐藏已归档" : "显示已归档" }}</button><BookOpenCheck :size="17" aria-hidden="true" /></div></header>
    <p v-if="cases.length === 0">已完成的诊断会自动保存到这里。</p>
    <ul v-else><li v-for="item in cases" :key="item.id"><button class="aiops-case-library__case" type="button" @click="$emit('select', item.taskId)"><strong>{{ item.alertName || item.service || '诊断案例' }}</strong><small>{{ item.archivedAt ? "已归档 · " : "" }}{{ item.service || '未提供服务名称' }} · {{ item.keywords.join(', ') || '未提取关键词' }}</small><span>{{ caseSummary(item.summary) }}</span></button><button class="aiops-case-library__document" type="button" title="打开生成的知识文档" :aria-label="`打开 ${item.alertName || item.service || '诊断案例'} 生成的知识文档`" @click="$emit('open-document', item.documentId)"><FolderOpen :size="16" aria-hidden="true" /></button></li></ul>
  </section>
</template>

<style scoped>
.aiops-case-library { border-top: 1px solid var(--line); padding: 1.15rem 1.2rem; }
header { align-items: center; display: flex; justify-content: space-between; }
header h3 { font-family: var(--font-serif); font-size: var(--text-title); font-weight: 600; margin: 0; }
header p { color: var(--text-tertiary); font-size: var(--text-small); margin: 0.25rem 0 0; }
.aiops-case-library__actions { align-items: center; display: flex; gap: 0.5rem; }
.aiops-case-library__filter { color: var(--text-tertiary); font-size: var(--text-small); padding: 0.2rem; }
.aiops-case-library__filter[aria-pressed="true"] { color: var(--accent-strong); }
.aiops-case-library > p { color: var(--text-tertiary); font-size: var(--text-small); margin: 0.8rem 0 0; }
ul { display: grid; gap: 0; list-style: none; margin: 0.7rem 0 0; padding: 0; }
li { align-items: center; border-top: 1px solid var(--line); display: grid; gap: 0.45rem; grid-template-columns: minmax(0, 1fr) 2rem; }
.aiops-case-library__case { display: grid; gap: 0.15rem; min-width: 0; padding: 0.6rem 0; text-align: left; width: 100%; }
.aiops-case-library__case:hover strong { color: var(--accent-strong); }
.aiops-case-library__document { align-items: center; border-radius: 4px; color: var(--text-secondary); display: inline-flex; height: 2rem; justify-content: center; width: 2rem; }
.aiops-case-library__document:hover { background: var(--surface-hover); color: var(--accent-strong); }
strong { font-size: var(--text-body); font-weight: 600; }
small, span { color: var(--text-tertiary); font-size: var(--text-small); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
span { color: var(--text-secondary); }
</style>
