import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

const aiopsViewSource = readFileSync(
  fileURLToPath(new URL("../src/views/AiopsView.vue", import.meta.url)),
  "utf8"
);
const reportPanelSource = readFileSync(
  fileURLToPath(new URL("../src/components/AiopsReportPanel.vue", import.meta.url)),
  "utf8"
);

describe("AIOps fixed workspace layout", () => {
  it("constrains the desktop workspace and prevents the console from growing with content", () => {
    expect(aiopsViewSource).toMatch(
      /\.aiops-view\s*\{[^}]*height:\s*100%;[^}]*overflow:\s*hidden;/s
    );
    expect(aiopsViewSource).toMatch(/\.aiops-view__console\s*\{[^}]*overflow:\s*hidden;/s);
    expect(aiopsViewSource).toMatch(
      /\.aiops-view__center\s*\{[^}]*grid-template-rows:\s*auto auto minmax\(0, 1fr\);[^}]*overflow:\s*hidden;/s
    );
  });

  it("keeps report metadata fixed and scrolls only the Markdown body", () => {
    expect(reportPanelSource).toMatch(
      /\.aiops-report\s*\{[^}]*grid-template-rows:\s*auto minmax\(0, 1fr\);[^}]*overflow:\s*hidden;/s
    );
    expect(reportPanelSource).toMatch(
      /\.aiops-report__document\s*\{[^}]*grid-template-rows:\s*auto minmax\(0, 1fr\) auto;[^}]*overflow:\s*hidden;/s
    );
    expect(reportPanelSource).toMatch(
      /\.aiops-report__document > :deep\(\.markdown-content\)\s*\{[^}]*overflow-y:\s*auto;/s
    );
  });

  it("switches to a reading-first two-column layout at 1440px and below", () => {
    expect(aiopsViewSource).toMatch(
      /@media \(max-width: 1440px\) \{[\s\S]*?\.aiops-view__console\s*\{[^}]*grid-template-columns:\s*15rem minmax\(0, 1fr\);[^}]*grid-template-rows:\s*auto auto;/s
    );
    expect(aiopsViewSource).toMatch(
      /@media \(max-width: 1440px\) \{[\s\S]*?\.aiops-view__center\s*\{[^}]*display:\s*block;[^}]*overflow:\s*visible;/s
    );
  });

  it("provides an expanded reading mode that hides side panels and lets the report grow", () => {
    expect(aiopsViewSource).toMatch(
      /\.aiops-view--reading \.aiops-view__console\s*\{[^}]*display:\s*block;[^}]*overflow:\s*visible;/s
    );
    expect(aiopsViewSource).toMatch(
      /\.aiops-view--reading \.aiops-view__left, \.aiops-view--reading \.aiops-view__right\s*\{[^}]*display:\s*none;/s
    );
  });
});
