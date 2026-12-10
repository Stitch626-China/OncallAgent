// @vitest-environment jsdom

import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";

import MarkdownContent from "../src/components/MarkdownContent.vue";

describe("MarkdownContent", () => {
  it("renders supported assistant Markdown", () => {
    const wrapper = mount(MarkdownContent, {
      props: { content: "## Recovery\n\nUse the **runbook** and `restart-api`." }
    });

    expect(wrapper.find("h2").text()).toBe("Recovery");
    expect(wrapper.find("strong").text()).toBe("runbook");
    expect(wrapper.find("code").text()).toBe("restart-api");
  });

  it("removes untrusted raw HTML from assistant Markdown", () => {
    const wrapper = mount(MarkdownContent, {
      props: { content: "Safe text <img src=x onerror=alert(1)>" }
    });

    expect(wrapper.html()).not.toContain("<img");
    expect(wrapper.text()).toContain("Safe text");
  });

  it("strips emoji from report headings but keeps assistant Markdown untouched", () => {
    const report = mount(MarkdownContent, {
      props: { content: "# 告警分析报告\n\n## 📋 活跃告警清单\n\n保留 📋 正文", mode: "report" }
    });
    const compact = mount(MarkdownContent, { props: { content: "## 📋 待办" } });

    expect(report.find("h2").text()).toBe("活跃告警清单");
    expect(report.text()).toContain("保留 📋 正文");
    expect(compact.find("h2").text()).toBe("📋 待办");
  });
});
