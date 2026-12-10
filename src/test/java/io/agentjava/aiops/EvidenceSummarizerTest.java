package io.agentjava.aiops;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceSummarizerTest {
  private static String mcp(Object payload) {
    return encode(obj("content", List.of(obj("text", encode(payload)))));
  }

  @Test
  void summarizesAggregateAndEmptySearchLog() {
    String summary =
        EvidenceSummarizer.summarize(
            "SearchLog", mcp(List.of(obj("total", 0, "err_cnt", 0, "slow_cnt", 0))));
    assertTrue(summary.contains("聚合结果为 0"));
    assertTrue(summary.contains("不支持根因确认"));
    assertTrue(EvidenceSummarizer.summarize("SearchLog", mcp(List.of())).contains("0 条记录"));
  }

  @Test
  void summarizesIndexAndCql() {
    String index =
        mcp(obj("status", true, "fields", List.of(obj("fieldName", "service"), obj("fieldName", "level"))));
    assertTrue(EvidenceSummarizer.summarize("DescribeIndex", index).contains("索引已开启"));
    assertTrue(EvidenceSummarizer.summarize("DescribeIndex", index).contains("service、level"));
    assertTrue(
        EvidenceSummarizer.summarize("TextToSearchLogQuery", encode(obj("query", "* | SELECT count(*)")))
            .contains("只读查询语句"));
  }

  @Test
  void summarizesRealLogSamples() {
    String log =
        mcp(
            List.of(
                obj(
                    "LogJson",
                    encode(obj("level", "ERROR", "service", "checkout", "message", "timeout")))));
    String summary = EvidenceSummarizer.summarize("SearchLog", log);
    assertTrue(summary.contains("命中 1 条日志"));
    assertTrue(summary.contains("ERROR"));
    assertTrue(summary.contains("timeout"));
  }
}
