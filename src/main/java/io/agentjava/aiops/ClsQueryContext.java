package io.agentjava.aiops;

import static io.agentjava.store.Json.*;

import io.agentjava.config.ProjectConfig;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** CLS scope and time bounds come from the request/configuration, not model arithmetic. */
final class ClsQueryContext {
  static final String SQL_RULES =
      "CLS的__TIMESTAMP__是毫秒BIGINT，不能直接传给date_format。"
          + "按分钟统计优先使用histogram(__TIMESTAMP__, INTERVAL 1 MINUTE)并GROUP BY该别名。"
          + "格式化时可使用date_format(from_unixtime(__TIMESTAMP__/1000.0, 'Asia/Shanghai'), '%H:%i')。"
          + "日志JSON中的timestamp等业务字段可能是字符串，不能假定其类型。"
          + "查询失败时依据真实错误修正SQL，不得将失败的查询描述为成功证据。";
  private static final Pattern PLACEHOLDER =
      Pattern.compile("(?i)(待替换|待填|placeholder|<[A-Za-z_][A-Za-z0-9_ -]*>|\\$\\{|\\{\\{)");
  private final Map<String, Object> scope;

  ClsQueryContext(ProjectConfig config, Map<String, Object> task) {
    var alert = map(map(task.get("inputPayload")).get("alert"));
    var annotations = map(alert.get("annotations"));
    String query = s(task, "query");
    String topic = named(query, "TopicId|clsTopicId", "[a-zA-Z0-9-]+");
    String region = named(query, "Region|clsRegion", "[a-z]+-[a-z]+");
    if (topic.isBlank()) topic = s(annotations, "clsTopicId");
    if (region.isBlank()) region = s(annotations, "clsRegion");
    if (topic.isBlank()) topic = config.text("clsLogUpload", "topicId");
    if (region.isBlank()) region = config.text("clsLogUpload", "region");
    long to = Instant.parse(s(task, "createdAt")).toEpochMilli();
    long from = to - Duration.ofMinutes(15).toMillis();
    var recent = Pattern.compile("(?:最近|近|过去)\\s*(\\d+)\\s*(分钟|小时|天)").matcher(query);
    if (recent.find()) {
      long amount = Long.parseLong(recent.group(1));
      long unit = switch (recent.group(2)) {
        case "小时" -> 3_600_000L;
        case "天" -> 86_400_000L;
        default -> 60_000L;
      };
      from = to - Math.multiplyExact(amount, unit);
    } else if (!s(alert, "startsAt").isBlank()) {
      try {
        from = Math.min(to - 60_000, Instant.parse(s(alert, "startsAt")).toEpochMilli() - 300_000);
      } catch (DateTimeException ignored) {
      }
    }
    String explicitFrom = named(query, "From", "\\d{13}"), explicitTo = named(query, "To", "\\d{13}");
    if (!explicitFrom.isBlank() && !explicitTo.isBlank()) {
      from = Long.parseLong(explicitFrom);
      to = Long.parseLong(explicitTo);
    } else {
      var dates = Pattern.compile("\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?(?:Z|[+-]\\d{2}:\\d{2})?").matcher(query);
      var times = new ArrayList<Long>();
      while (dates.find()) times.add(timestamp(dates.group()));
      if (times.size() >= 2) {
        from = times.get(0);
        to = times.get(1);
      }
    }
    if (from < 0 || from >= to) throw new IllegalArgumentException("CLS查询时间范围无效：开始时间须早于结束时间");
    scope = obj("Region", region, "TopicId", topic, "From", from, "To", to);
  }

  Map<String, Object> scope() {
    return scope;
  }

  Map<String, Object> arguments(
      String tool, Map<String, Object> planned, Map<String, Object> schema,
      List<Map<String, Object>> evidence) {
    var args = new LinkedHashMap<>(planned);
    if (Set.of("SearchLog", "TextToSearchLogQuery").contains(tool)) {
      var properties = map(schema.get("properties"));
      for (String key : List.of("Region", "TopicId")) {
        if (!s(scope, key).isBlank() && (properties.containsKey(key) || args.containsKey(key))) {
          args.put(key, scope.get(key));
          if (key.equals("TopicId")) args.remove("Topics");
        }
      }
      if (tool.equals("SearchLog")) {
        for (String key : List.of("From", "To"))
          if (properties.containsKey(key) || args.containsKey(key)) args.put(key, scope.get(key));
        String cql = convertedQuery(evidence);
        boolean unusedConversion = false;
        for (int i = evidence.size() - 1; i >= 0; i--) {
          String source = s(evidence.get(i), "source");
          if (source.equals("SearchLog")) break;
          if (source.equals("TextToSearchLogQuery")) {
            unusedConversion = true;
            break;
          }
        }
        if (!cql.isBlank() && (containsPlaceholder(args.get("Query")) || unusedConversion))
          args.put("Query", cql);
      }
    }
    if (containsPlaceholder(args))
      throw new IllegalArgumentException("工具参数仍含未解析的占位值，未发送查询：" + tool);
    for (Object key : (List<?>) schema.getOrDefault("required", List.of()))
      if (!args.containsKey(str(key)) || args.get(str(key)) == null
          || args.get(str(key)) instanceof String value && value.isBlank())
        throw new IllegalArgumentException("工具缺少必填参数：" + tool + "." + key);
    if (tool.equals("SearchLog") && args.containsKey("From") && args.containsKey("To")) {
      if (!(args.get("From") instanceof Number) || !(args.get("To") instanceof Number)
          || ((Number) args.get("From")).longValue() >= ((Number) args.get("To")).longValue())
        throw new IllegalArgumentException("SearchLog时间范围无效");
    }
    return args;
  }

  private static String convertedQuery(List<Map<String, Object>> evidence) {
    String query = "";
    for (var item : evidence) {
      if (!s(item, "source").equals("TextToSearchLogQuery")) continue;
      for (var block : maps(map(map(item.get("payload")).get("result")).get("content"))) {
        String text = s(block, "text");
        try {
          var choices = maps(decode(text).get("Choices"));
          if (!choices.isEmpty()) text = s(map(choices.get(0).get("Message")), "Content");
        } catch (Exception ignored) {
        }
        var sql = Pattern.compile("(?is)```(?:sql|cql)?\\s*(.*?)```").matcher(text.replace("\\n", "\n"));
        if (sql.find() && !sql.group(1).isBlank()) query = sql.group(1).trim();
      }
    }
    return query;
  }

  private static boolean containsPlaceholder(Object value) {
    if (value instanceof Map<?, ?> map) return map.values().stream().anyMatch(ClsQueryContext::containsPlaceholder);
    if (value instanceof List<?> list) return list.stream().anyMatch(ClsQueryContext::containsPlaceholder);
    return value instanceof String text && PLACEHOLDER.matcher(text).find();
  }

  private static String named(String query, String names, String value) {
    var match = Pattern.compile("(?i)(?:" + names + ")\\s*[=:：]\\s*[\"']?(" + value + ")").matcher(query);
    return match.find() ? match.group(1) : "";
  }

  private static long timestamp(String text) {
    text = text.replace(' ', 'T');
    try {
      return OffsetDateTime.parse(text).toInstant().toEpochMilli();
    } catch (DateTimeException e) {
      return LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
    }
  }
}
