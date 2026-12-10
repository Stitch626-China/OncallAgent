package io.agentjava.aiops;

import static io.agentjava.store.Json.*;

import io.agentjava.knowledge.DocumentSplitter;
import io.agentjava.store.Json;
import java.util.*;

/**
 * 把 MCP 原始返回压缩成一条可读证据结论。
 * 原始数据仍完整保存在 evidence.payload，摘要只用于界面展示和报告输入。
 */
public final class EvidenceSummarizer {
  private static final List<String> AGGREGATE_KEYS =
      List.of("total", "count", "err_cnt", "error_count", "slow_cnt", "slow_count");

  private EvidenceSummarizer() {}

  public static String summarize(String tool, String output) {
    Object value;
    try {
      value = unwrap(Json.MAPPER.readValue(output, Object.class));
    } catch (Exception error) {
      return DocumentSplitter.excerpt(output, 200);
    }
    return DocumentSplitter.excerpt(
        switch (tool) {
          case "SearchLog" -> searchLog(value);
          case "DescribeIndex" -> describeIndex(value);
          case "TextToSearchLogQuery" -> "已生成只读查询语句，未返回日志数据";
          default -> generic(value);
        },
        300);
  }

  private static Object unwrap(Object value) {
    for (int depth = 0; depth < 4; depth++) {
      if (value instanceof String text) {
        Object next = parse(text);
        if (next == null || next instanceof String) break;
        value = next;
        continue;
      }
      List<Map<String, Object>> content = maps(map(value).get("content"));
      if (content.size() != 1 || !(content.get(0).get("text") instanceof String text)) break;
      Object next = parse(text);
      if (next == null) break;
      value = next;
    }
    return value;
  }

  private static Object parse(String text) {
    try {
      return Json.MAPPER.readValue(text, Object.class);
    } catch (Exception error) {
      return null;
    }
  }

  private static Map<String, Object> row(Object value) {
    return value instanceof String text ? map(parse(text)) : map(value);
  }

  private static String searchLog(Object value) {
    if (value instanceof List<?> rows) {
      if (rows.isEmpty()) return "窗口内无匹配日志：0 条记录，不支持根因确认";
      var first = row(rows.get(0));
      if (isAggregate(first)) return aggregateText(first);
      return "命中 " + rows.size() + " 条日志" + logDetail(first);
    }
    var row = map(value);
    var records = maps(row.get("records"));
    if (!records.isEmpty()) {
      var first = records.get(0);
      if (isAggregate(first)) return aggregateText(first);
      int count = row.get("recordCount") instanceof Number ? n(row.get("recordCount")) : records.size();
      return "命中 " + (count > 0 ? count : records.size()) + " 条日志" + logDetail(first);
    }
    if (isAggregate(row)) return aggregateText(row);
    if (row.get("recordCount") instanceof Number count)
      return n(count) == 0 ? "窗口内无匹配日志：0 条记录，不支持根因确认" : "命中 " + n(count) + " 条日志";
    if (row.get("total") instanceof Number total)
      return n(total) == 0 ? "窗口内无匹配日志：0 条记录，不支持根因确认" : "命中 " + n(total) + " 条日志";
    return generic(value);
  }

  private static boolean isAggregate(Map<String, Object> row) {
    return AGGREGATE_KEYS.stream().anyMatch(row::containsKey);
  }

  private static String aggregateText(Map<String, Object> row) {
    var parts = new ArrayList<String>();
    for (String key : AGGREGATE_KEYS)
      if (row.get(key) instanceof Number) parts.add(key + "=" + row.get(key));
    boolean zero =
        AGGREGATE_KEYS.stream()
            .filter(key -> row.get(key) instanceof Number)
            .allMatch(key -> n(row.get(key)) == 0);
    return zero
        ? "聚合结果为 0：窗口内无匹配数据，不支持根因确认"
        : "聚合结果：" + String.join("，", parts);
  }

  private static String logDetail(Map<String, Object> row) {
    var value = row.get("LogJson") instanceof String raw ? map(parse(raw)) : row;
    var parts = new ArrayList<String>();
    for (String key : List.of("timestamp", "level", "service", "message", "latency_ms"))
      if (!str(value.get(key)).isBlank()) parts.add(str(value.get(key)));
    return parts.isEmpty()
        ? ""
        : "；样本：" + String.join(" · ", parts.subList(0, Math.min(4, parts.size())));
  }

  private static String describeIndex(Object value) {
    var row = map(value);
    var info =
        row.containsKey("status") || row.containsKey("Status") || row.containsKey("fields")
            ? row
            : firstObject(row);
    Object status = info.containsKey("status") ? info.get("status") : info.get("Status");
    var fields = fieldNames(info.get("fields"));
    if (status == null && fields.isEmpty()) return generic(value);
    boolean enabled =
        Boolean.TRUE.equals(status)
            || "true".equalsIgnoreCase(str(status))
            || "1".equals(str(status));
    return (enabled ? "索引已开启" : "索引未开启或状态未知")
        + (fields.isEmpty()
            ? ""
            : "，已建字段索引：" + String.join("、", fields.subList(0, Math.min(6, fields.size()))));
  }

  private static Map<String, Object> firstObject(Map<String, Object> row) {
    for (Object item : row.values()) if (item instanceof Map<?, ?>) return map(item);
    return row;
  }

  private static List<String> fieldNames(Object value) {
    if (value instanceof Map<?, ?> fields)
      return fields.keySet().stream().map(String::valueOf).toList();
    var names = new ArrayList<String>();
    for (var field : maps(value)) {
      String name = !s(field, "fieldName").isBlank() ? s(field, "fieldName") : s(field, "name");
      if (!name.isBlank()) names.add(name);
    }
    if (names.isEmpty() && value instanceof List<?> items)
      for (Object item : items)
        if (item instanceof String text && !text.isBlank()) names.add(text);
    return names;
  }

  private static String generic(Object value) {
    if (value == null) return "工具未返回数据";
    if (value instanceof List<?> items) return "返回 " + items.size() + " 项结果";
    if (value instanceof Map<?, ?> row) {
      var parts = new ArrayList<String>();
      for (var entry : row.entrySet()) {
        if (parts.size() >= 4) break;
        Object item = entry.getValue();
        if (item instanceof String || item instanceof Number || item instanceof Boolean)
          parts.add(entry.getKey() + "=" + item);
      }
      return parts.isEmpty() ? "已返回结构化结果（" + row.size() + " 个字段）" : String.join("，", parts);
    }
    return str(value);
  }
}
