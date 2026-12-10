<script setup lang="ts">
import { BookOpen, ChevronDown, GitBranch, Wrench } from "lucide-vue-next";
import { computed, ref } from "vue";

import type {
  AiopsDiagnosticEvidence,
  AiopsDiagnosticEvidenceChain,
  AiopsDiagnosticStep,
  ToolCallAudit
} from "@agent-java/api-contracts";

import {
  digestEvidence,
  digestToolCall,
  evidenceToneLabel,
  toolIntent
} from "../aiops/evidenceDigest";
import AsyncStatusBadge from "./AsyncStatusBadge.vue";
import UserFeedbackControl from "./UserFeedbackControl.vue";

const props = defineProps<{ readonly chain: AiopsDiagnosticEvidenceChain | null }>();
const visiblePhases = new Set(["planner", "executor", "execute", "replanner"]);
const toolLimit = 8;
const toolsExpanded = ref(false);

const executionSteps = computed(() =>
  [...(props.chain?.steps ?? [])]
    .filter((step) => visiblePhases.has(step.phase.toLowerCase()))
    .sort((left, right) => left.sequence - right.sequence)
);

function record(value: unknown): Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
}

function stepTitle(step: AiopsDiagnosticStep): string {
  const payload = record(step.payload);
  if (step.phase === "planner") {
    const plan = Array.isArray(payload.plan) ? payload.plan : [];
    return `Planner · 生成 ${plan.length || 1} 步诊断计划`;
  }
  if (step.phase === "executor" || step.phase === "execute") {
    const planStep = record(payload.planStep ?? payload);
    const purpose = typeof planStep.purpose === "string" ? planStep.purpose : "执行诊断步骤";
    return `Executor · ${purpose}`;
  }
  const continuing =
    payload.decision === "executor" ||
    (payload.decision === undefined && Array.isArray(payload.plan) && payload.plan.length > 0);
  return `Replanner · ${continuing ? "调整计划并继续执行" : "证据汇总完成，进入报告"}`;
}

function stepOutput(step: AiopsDiagnosticStep): readonly string[] {
  const payload = record(step.payload);
  if (step.phase === "planner") {
    const plan = Array.isArray(payload.plan) ? payload.plan.map(record) : [];
    const lines = plan.slice(0, 5).map((item, index) => {
      const purpose = typeof item.purpose === "string" ? item.purpose : "收集诊断证据";
      const tool = typeof item.tool === "string" ? item.tool : "未指定工具";
      return `${index + 1}. ${purpose}（${tool}）`;
    });
    const evidenceLine =
      payload.noSopMatched === true ||
      (payload.noSopMatched === undefined &&
        !(props.chain?.evidence.some((item) => item.kind === "knowledge_reference") ?? false))
        ? "未命中 SOP，计划退化为通用诊断流程。"
        : "计划已参考可访问的 SOP 或历史案例。";
    return [evidenceLine, ...lines];
  }
  if (step.phase === "executor" || step.phase === "execute") {
    const tool = typeof payload.tool === "string" ? payload.tool : "未指定工具";
    return [`调用 ${tool} 收集真实数据。`, `执行状态：${step.status}`];
  }
  const planIndex =
    typeof payload.planIndex === "number"
      ? payload.planIndex
      : typeof payload.next === "number"
        ? payload.next
        : 0;
  const planLength =
    typeof payload.planLength === "number"
      ? payload.planLength
      : Array.isArray(payload.plan)
        ? payload.plan.length
        : 0;
  return [
    `计划进度：${planIndex}/${planLength}`,
    payload.executionFailed === true ? "检测到执行失败，停止后续步骤。" : "已根据现有结果完成下一步判断。"
  ];
}

const latestReport = computed(() => {
  const reports = props.chain?.reports ?? [];
  return reports[reports.length - 1] ?? null;
});

const conclusion = computed(() => {
  const payload = record(latestReport.value?.payload);
  const rootCause = typeof payload.rootCause === "string" ? payload.rootCause.trim() : "";
  if (rootCause && rootCause !== "未确认")
    return rootCause.length > 120 ? `${rootCause.slice(0, 117)}...` : rootCause;
  const summary = typeof payload.summary === "string" ? payload.summary.trim() : "";
  if (!summary) return "根因未确认，请结合证据判断。";
  return summary.length > 120 ? `${summary.slice(0, 117)}...` : summary;
});

const evidenceById = computed(
  () => new Map((props.chain?.evidence ?? []).map((item) => [item.id, item]))
);

const reportEvidence = computed(() => {
  const ids = latestReport.value?.evidenceIds ?? [];
  const all = props.chain?.evidence ?? [];
  if (ids.length === 0) return all;
  return ids
    .map((id) => evidenceById.value.get(id))
    .filter((item): item is AiopsDiagnosticEvidence => item !== undefined);
});

const evidenceItems = computed(() =>
  reportEvidence.value
    .slice(0, 6)
    .map((evidence) => ({ evidence, digest: digestEvidence(evidence) }))
);

const otherEvidenceItems = computed(() => {
  const shown = new Set(evidenceItems.value.map((item) => item.evidence.id));
  return (props.chain?.evidence ?? [])
    .filter((evidence) => !shown.has(evidence.id))
    .map((evidence) => ({ evidence, digest: digestEvidence(evidence) }));
});

const purposeByStep = computed(() => {
  const purposes = new Map<string, string>();
  for (const step of props.chain?.steps ?? []) {
    const payload = record(step.payload);
    const purpose =
      typeof record(payload.planStep).purpose === "string"
        ? String(record(payload.planStep).purpose)
        : typeof payload.purpose === "string"
          ? payload.purpose
          : "";
    if (purpose) purposes.set(step.id, purpose);
  }
  return purposes;
});

const evidenceByTool = computed(() => {
  const items = new Map<string, AiopsDiagnosticEvidence>();
  for (const evidence of props.chain?.evidence ?? [])
    if (evidence.toolCallId) items.set(evidence.toolCallId, evidence);
  return items;
});

const toolItems = computed(() =>
  (props.chain?.toolCalls ?? []).map((tool) => {
    const evidence = evidenceByTool.value.get(tool.id);
    return {
      tool,
      digest: digestToolCall(tool, evidence),
      intent: toolIntent(
        tool.toolName,
        evidence ? purposeByStep.value.get(evidence.stepId ?? "") : undefined
      )
    };
  })
);

const visibleTools = computed(() =>
  toolsExpanded.value ? toolItems.value : toolItems.value.slice(0, toolLimit)
);
const hiddenToolCount = computed(() => Math.max(0, toolItems.value.length - toolLimit));
const failedToolCount = computed(
  () =>
    (props.chain?.toolCalls ?? []).filter(
      (tool) => tool.status === "failed" || Boolean(tool.errorMessage)
    ).length
);
const runSummary = computed(
  () =>
    `${executionSteps.value.length} 步 · ${props.chain?.toolCalls.length ?? 0} 次工具调用` +
    (failedToolCount.value ? ` · ${failedToolCount.value} 次失败` : "")
);

function toneClass(tone: string): string {
  return `aiops-execution__tone aiops-execution__tone--${tone}`;
}
</script>

<template>
  <section class="aiops-execution" aria-label="诊断执行链">
    <header>
      <div><h3>执行与证据</h3><p>报告结论、引用证据与执行记录</p></div>
      <GitBranch :size="18" aria-hidden="true" />
    </header>

    <p v-if="chain === null" class="aiops-execution__empty">
      选择一项诊断，查看报告引用的证据和执行记录。
    </p>
    <template v-else>
      <section class="aiops-execution__verdict" aria-label="诊断结论">
        <span>诊断结论</span>
        <p>{{ conclusion }}</p>
      </section>

      <section class="aiops-execution__evidence" aria-label="报告证据">
        <header>
          <h4><BookOpen :size="15" aria-hidden="true" />报告证据</h4>
          <span>{{ reportEvidence.length }}</span>
        </header>
        <ol v-if="evidenceItems.length">
          <li v-for="(item, index) in evidenceItems" :key="item.evidence.id">
            <span class="aiops-execution__index">{{ index + 1 }}</span>
            <div>
              <strong class="aiops-execution__headline">{{ item.digest.headline }}</strong>
              <p v-for="line in item.digest.details" :key="line">{{ line }}</p>
              <small>
                <span :class="toneClass(item.digest.tone)">{{ evidenceToneLabel[item.digest.tone] }}</span>
                {{ item.evidence.source }} · {{ item.evidence.id }}
              </small>
            </div>
          </li>
        </ol>
        <p v-else class="aiops-execution__empty">报告未关联可读取的证据。</p>

        <details v-if="otherEvidenceItems.length" class="aiops-execution__others">
          <summary>
            <span>其余证据 {{ otherEvidenceItems.length }} 条</span>
            <ChevronDown :size="15" aria-hidden="true" />
          </summary>
          <ol>
            <li v-for="item in otherEvidenceItems" :key="item.evidence.id">
              <div>
                <strong class="aiops-execution__headline">{{ item.digest.headline }}</strong>
                <p v-for="line in item.digest.details" :key="line">{{ line }}</p>
                <small>
                  <span :class="toneClass(item.digest.tone)">{{ evidenceToneLabel[item.digest.tone] }}</span>
                  {{ item.evidence.source }} · {{ item.evidence.id }}
                </small>
              </div>
            </li>
          </ol>
        </details>
      </section>

      <details class="aiops-execution__runs">
        <summary>
          <span><strong>执行记录</strong><small>{{ runSummary }}</small></span>
          <ChevronDown :size="15" aria-hidden="true" />
        </summary>

        <ol v-if="executionSteps.length" class="aiops-execution__steps">
          <li v-for="(step, position) in executionSteps" :key="step.id">
            <span class="aiops-execution__index">{{ position + 1 }}</span>
            <div>
              <strong>{{ stepTitle(step) }}</strong>
              <div class="aiops-execution__output">
                <p v-for="line in stepOutput(step)" :key="line">{{ line }}</p>
              </div>
              <UserFeedbackControl target-type="diagnostic_step" :target-id="step.id" compact />
            </div>
          </li>
        </ol>
        <p v-else class="aiops-execution__empty">该任务还没有可展示的执行步骤。</p>

        <section class="aiops-execution__tools" aria-label="工具调用">
          <header>
            <h4><Wrench :size="15" aria-hidden="true" />工具调用</h4>
            <span>{{ toolItems.length }}</span>
          </header>
          <div v-if="toolItems.length" class="aiops-execution__tool-list">
            <details v-for="item in visibleTools" :key="item.tool.id">
              <summary>
                <span>
                  <strong :title="item.tool.toolName">{{ item.tool.toolName }}</strong>
                  <AsyncStatusBadge :status="item.tool.status" compact />
                  <small :title="item.intent">{{ item.intent }}</small>
                </span>
                <ChevronDown :size="15" aria-hidden="true" />
              </summary>
              <div class="aiops-execution__tool-output">
                <p class="aiops-execution__headline">{{ item.digest.headline }}</p>
                <p v-for="line in item.digest.details" :key="line">{{ line }}</p>
              </div>
            </details>
          </div>
          <p v-else class="aiops-execution__empty">该任务没有工具调用。</p>
          <button
            v-if="hiddenToolCount > 0 && !toolsExpanded"
            type="button"
            class="aiops-execution__more"
            @click="toolsExpanded = true"
          >
            查看其余 {{ hiddenToolCount }} 次调用
          </button>
        </section>
      </details>
    </template>
  </section>
</template>

<style scoped>
.aiops-execution { min-width: 0; padding: 1.15rem 1.2rem; }
.aiops-execution > header { align-items: center; display: flex; justify-content: space-between; }
.aiops-execution > header h3 { font-family: var(--font-serif); font-size: var(--text-title); font-weight: 600; margin: 0; }
.aiops-execution > header p { color: var(--text-tertiary); font-size: var(--text-small); margin: 0.25rem 0 0; }
.aiops-execution__empty { color: var(--text-tertiary); font-size: var(--text-small); line-height: 1.6; margin: 0.85rem 0 0; }
.aiops-execution__verdict { border-left: 2px solid var(--accent-border); margin-top: 1rem; padding: 0.1rem 0 0.1rem 0.7rem; }
.aiops-execution__verdict span { color: var(--text-tertiary); font-size: var(--text-small); }
.aiops-execution__verdict p { color: var(--text-primary); font-size: var(--text-small); line-height: 1.6; margin: 0.25rem 0 0; overflow-wrap: anywhere; }
.aiops-execution__evidence { border-top: 1px solid var(--line); margin-top: 1rem; padding-top: 0.85rem; }
.aiops-execution__evidence > header { align-items: center; display: flex; justify-content: space-between; }
.aiops-execution__evidence h4 { align-items: center; color: var(--text-secondary); display: flex; font-size: var(--text-small); font-weight: 600; gap: 0.35rem; margin: 0; }
.aiops-execution__evidence > header > span { color: var(--text-tertiary); font-size: var(--text-small); }
.aiops-execution__evidence ol { display: grid; gap: 0.85rem; list-style: none; margin: 0.8rem 0 0; padding: 0; }
.aiops-execution__evidence li { display: grid; gap: 0.55rem; grid-template-columns: 1.5rem minmax(0, 1fr); }
.aiops-execution__evidence li > div { min-width: 0; }
.aiops-execution__headline { display: block; font-size: var(--text-small); font-weight: 600; line-height: 1.55; overflow-wrap: anywhere; }
.aiops-execution__evidence p { color: var(--text-secondary); font-size: var(--text-small); line-height: 1.55; margin: 0.2rem 0 0; overflow-wrap: anywhere; }
.aiops-execution__evidence small { color: var(--text-tertiary); display: block; font-size: var(--text-small); margin-top: 0.3rem; overflow-wrap: anywhere; }
.aiops-execution__evidence small .aiops-execution__tone { display: inline-flex; margin-right: 0.3rem; vertical-align: 0.1rem; }
.aiops-execution__tone { border: 1px solid var(--line); border-radius: 3px; color: var(--text-tertiary); flex: 0 0 auto; font-size: var(--text-small); line-height: 1.25; padding: 0.05rem 0.3rem; }
.aiops-execution__tone--supports { background: var(--accent-soft); border-color: var(--accent-border); color: var(--accent-strong); }
.aiops-execution__tone--failed { background: var(--status-danger-bg); border-color: var(--status-danger-border); color: var(--danger); }
.aiops-execution__others { border-top: 1px solid var(--line); margin-top: 0.9rem; padding-top: 0.5rem; }
.aiops-execution__others summary, .aiops-execution__runs > summary { align-items: center; cursor: pointer; display: flex; justify-content: space-between; list-style: none; min-height: 2rem; }
.aiops-execution__others summary::-webkit-details-marker, .aiops-execution__runs > summary::-webkit-details-marker { display: none; }
.aiops-execution__others summary span { color: var(--text-secondary); font-size: var(--text-small); }
.aiops-execution__others summary svg, .aiops-execution__runs > summary svg { color: var(--text-tertiary); flex: 0 0 auto; transition: transform var(--transition-fast); }
.aiops-execution__others[open] summary svg, .aiops-execution__runs[open] > summary svg { transform: rotate(180deg); }
.aiops-execution__others ol { margin-top: 0.6rem; }
.aiops-execution__others li { grid-template-columns: minmax(0, 1fr); }
.aiops-execution__runs { border-top: 1px solid var(--line); margin-top: 1rem; min-width: 0; padding-top: 0.35rem; }
.aiops-execution__runs > summary > span { align-items: baseline; display: flex; gap: 0.5rem; min-width: 0; }
.aiops-execution__runs > summary strong { font-size: var(--text-small); font-weight: 600; }
.aiops-execution__runs > summary small { color: var(--text-tertiary); font-size: var(--text-small); }
.aiops-execution__steps { display: grid; gap: 0; list-style: none; margin: 0.6rem 0 0; padding: 0; }
.aiops-execution__steps li { display: grid; gap: 0.65rem; grid-template-columns: 1.5rem minmax(0, 1fr); padding-bottom: 1rem; position: relative; }
.aiops-execution__steps li > div { min-width: 0; }
.aiops-execution__steps li:not(:last-child)::after { background: var(--line-strong); content: ""; height: calc(100% - 1.6rem); left: 0.72rem; position: absolute; top: 1.6rem; width: 1px; }
.aiops-execution__index { align-items: center; background: transparent; border: 1px solid var(--accent-border); color: var(--accent-strong); display: inline-flex; font-family: var(--font-serif); font-size: var(--text-small); font-variant-numeric: tabular-nums; height: 1.5rem; justify-content: center; position: relative; width: 1.5rem; z-index: 1; }
.aiops-execution__steps strong { display: block; font-size: var(--text-small); font-weight: 600; line-height: 1.5; overflow-wrap: anywhere; padding-top: 0.15rem; }
.aiops-execution__output, .aiops-execution__tool-output { border-left: 1px solid var(--line-strong); color: var(--text-secondary); margin-top: 0.45rem; padding: 0.05rem 0 0.05rem 0.65rem; }
.aiops-execution__output p, .aiops-execution__tool-output p { font-size: var(--text-small); line-height: 1.6; margin: 0.2rem 0; overflow-wrap: anywhere; word-break: break-word; }
.aiops-execution__tools { border-top: 1px solid var(--line); margin-top: 0.15rem; padding-top: 1rem; }
.aiops-execution__tools > header { align-items: center; display: flex; justify-content: space-between; }
.aiops-execution__tools h4 { align-items: center; color: var(--text-secondary); display: flex; font-size: var(--text-small); font-weight: 600; gap: 0.35rem; margin: 0; }
.aiops-execution__tools > header > span { color: var(--text-tertiary); font-size: var(--text-small); }
.aiops-execution__tool-list { display: grid; gap: 0; grid-template-columns: minmax(0, 1fr); margin-top: 0.6rem; }
.aiops-execution__tool-list details { border-top: 1px solid var(--line); min-width: 0; padding: 0.35rem 0; }
.aiops-execution__tool-list summary { align-items: center; cursor: pointer; display: flex; justify-content: space-between; list-style: none; min-height: 2rem; }
.aiops-execution__tool-list summary::-webkit-details-marker { display: none; }
.aiops-execution__tool-list summary > span { align-items: center; display: flex; flex: 1 1 auto; flex-wrap: wrap; gap: 0.3rem 0.45rem; min-width: 0; }
.aiops-execution__tool-list summary strong { flex: 1 1 auto; font-size: var(--text-small); font-weight: 600; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.aiops-execution__tool-list summary :deep(.async-status-badge) { flex: 0 0 auto; }
.aiops-execution__tool-list summary small { color: var(--text-tertiary); flex: 1 0 100%; font-size: var(--text-small); min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.aiops-execution__tool-list summary > svg { color: var(--text-tertiary); flex: 0 0 auto; transition: transform var(--transition-fast); }
.aiops-execution__tool-list details[open] summary > svg { transform: rotate(180deg); }
.aiops-execution__more { color: var(--accent-strong); font-size: var(--text-small); margin-top: 0.5rem; padding: 0.2rem 0; }
@media (max-width: 560px) { .aiops-execution { padding: 1rem; } }
</style>
