<script setup lang="ts">
import { Activity, Trash2 } from "lucide-vue-next";

import type { AiopsDiagnosticSummary } from "@agent-java/api-contracts";

import AsyncStatusBadge from "./AsyncStatusBadge.vue";

defineEmits<{ select: [diagnosticId: string]; "load-more": []; "toggle-archived": []; delete: [diagnosticId: string] }>();
defineProps<{
  readonly activeDiagnosticId: string | null;
  readonly tasks: readonly AiopsDiagnosticSummary[];
  readonly hasMore?: boolean;
  readonly isLoadingMore?: boolean;
  readonly showArchived?: boolean;
}>();

function taskDate(value: string): string {
  return new Intl.DateTimeFormat("zh-CN", { month: "numeric", day: "numeric", hour: "2-digit", minute: "2-digit" }).format(new Date(value));
}

function canDelete(status: string): boolean {
  return ["succeeded", "failed", "cancelled"].includes(status);
}
</script>

<template>
  <aside class="aiops-history" aria-label="诊断历史">
    <header><p>诊断历史</p><div class="aiops-history__actions"><button type="button" class="aiops-history__filter" :aria-pressed="showArchived" @click="$emit('toggle-archived')">{{ showArchived ? "隐藏已归档" : "显示已归档" }}</button><Activity :size="16" aria-hidden="true" /></div></header>
    <p v-if="tasks.length === 0" class="aiops-history__empty">还没有诊断记录。</p>
    <ul v-else>
      <li v-for="task in tasks" :key="task.id" class="aiops-history__item"><button type="button" class="aiops-history__task" :aria-current="task.id === activeDiagnosticId ? 'page' : undefined" :class="{ 'aiops-history__task--active': task.id === activeDiagnosticId }" @click="$emit('select', task.id)"><span><strong>{{ task.query }}</strong><small>{{ task.archivedAt ? "已归档 · " : "" }}{{ taskDate(task.updatedAt) }}</small></span><AsyncStatusBadge :status="task.status" compact /></button><button v-if="canDelete(task.status)" type="button" class="aiops-history__delete" :title="`删除 ${task.query}`" :aria-label="`删除 ${task.query}`" @click.stop="$emit('delete', task.id)"><Trash2 :size="14" aria-hidden="true" /></button></li>
    </ul>
    <button v-if="hasMore" type="button" class="aiops-history__more" :disabled="isLoadingMore" @click="$emit('load-more')">{{ isLoadingMore ? "加载中…" : "加载更多" }}</button>
  </aside>
</template>

<style scoped>
.aiops-history { border-top: 1px solid var(--line); min-width: 0; }
header { align-items: center; border-bottom: 1px solid var(--line); display: flex; justify-content: space-between; min-height: 3.2rem; padding: 0 0.85rem; }
header p { color: var(--text-secondary); font-size: var(--text-small); font-weight: 600; margin: 0; }
.aiops-history__actions { align-items: center; display: flex; gap: 0.5rem; }
.aiops-history__filter { color: var(--text-tertiary); font-size: var(--text-small); padding: 0.2rem; }
.aiops-history__filter[aria-pressed="true"] { color: var(--accent-strong); }
.aiops-history__empty { color: var(--text-tertiary); font-size: var(--text-small); margin: 1rem; }
ul { list-style: none; margin: 0; padding: 0.35rem; }
.aiops-history__item { align-items: center; display: flex; gap: 0.15rem; }
.aiops-history__task { align-items: center; border-left: 2px solid transparent; border-radius: 4px; color: var(--text-secondary); display: flex; flex: 1; gap: 0.5rem; justify-content: space-between; min-height: 3.6rem; min-width: 0; padding: 0.5rem; text-align: left; width: 100%; }
.aiops-history__task:hover { background: var(--surface-hover); color: var(--text-primary); }
.aiops-history__task > span { display: grid; flex: 1; min-width: 0; }
strong { font-size: var(--text-body); font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
small { color: var(--text-tertiary); font-size: var(--text-small); margin-top: 0.2rem; }
.aiops-history__task--active { background: var(--surface-selected); border-left-color: var(--accent); color: var(--text-primary); }
.aiops-history__delete { align-items: center; border-radius: 4px; color: var(--text-tertiary); display: inline-flex; flex-shrink: 0; height: 2rem; justify-content: center; opacity: 0; width: 2rem; }
.aiops-history__delete:hover { background: var(--surface-hover); color: var(--danger); }
.aiops-history__item:hover .aiops-history__delete, .aiops-history__item:focus-within .aiops-history__delete { opacity: 1; }
.aiops-history__more { color: var(--accent-strong); font-size: var(--text-small); margin: 0 0.85rem 0.7rem; padding: 0.4rem 0; text-align: left; width: calc(100% - 1.7rem); }
.aiops-history__more:disabled { color: var(--text-tertiary); }
@media (max-width: 860px) { .aiops-history { border-bottom: 1px solid var(--line); max-height: 14rem; overflow-y: auto; } }
</style>
