package io.agentjava.aiops;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;

import io.agentjava.config.ProjectConfig;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class ClsQueryContextTest {
  @TempDir Path root;
  ProjectConfig config;
  Map<String, Object> schema = obj("properties", obj("From", obj(), "To", obj(), "Region", obj(), "TopicId", obj()));

  @BeforeEach
  void setup() throws Exception {
    Files.createDirectories(root.resolve("config"));
    Files.writeString(root.resolve("config/project.json"), encode(obj("clsLogUpload", obj("region", "ap-guangzhou", "topicId", "configured-topic"))));
    Files.writeString(root.resolve("config/user.project.json"), "{}");
    config = new ProjectConfig(root);
  }

  @Test
  void alertScopeAndServerTimeReplaceGuessedYearAndResolveActualCql() {
    var task = obj("query", "检查网关告警", "createdAt", "2026-10-04T14:14:32Z", "inputPayload",
        obj("alert", obj("startsAt", "2026-10-04T14:09:26Z", "annotations",
            obj("clsRegion", "ap-shanghai", "clsTopicId", "alert-topic"))));
    var result = obj("Choices", List.of(obj("Message", obj("Content", "[T]真实结果[/T]\n```sql\nservice:api-gateway\n```"))));
    var evidence = List.of(obj("source", "TextToSearchLogQuery", "payload", obj("result",
        obj("content", List.of(obj("text", encode(result)))))));
    var args = new ClsQueryContext(config, task).arguments("SearchLog",
        obj("Region", "guessed", "TopicId", "待替换为TopicId", "Query", "待替换为CQL", "From", 1759586972000L, "To", 1759587272000L), schema, evidence);
    assertEquals("alert-topic", args.get("TopicId"));
    assertEquals("ap-shanghai", args.get("Region"));
    assertEquals(Instant.parse("2026-10-04T14:04:26Z").toEpochMilli(), args.get("From"));
    assertEquals(Instant.parse("2026-10-04T14:14:32Z").toEpochMilli(), args.get("To"));
    assertEquals("service:api-gateway", args.get("Query"));
  }

  @Test
  void explicitHistoricalBoundsAndTopicOverrideDefaultsAndAlert() {
    var task = obj("query", "Region=ap-beijing TopicId=user-topic 查询2026-10-04T19:00:00+08:00到2026-10-04T20:00:00+08:00",
        "createdAt", "2026-10-04T14:14:32Z");
    var args = new ClsQueryContext(config, task).arguments("SearchLog", obj("Query", "*"), schema, List.of());
    assertEquals("user-topic", args.get("TopicId"));
    assertEquals("ap-beijing", args.get("Region"));
    assertEquals(Instant.parse("2026-10-04T11:00:00Z").toEpochMilli(), args.get("From"));
    assertEquals(Instant.parse("2026-10-04T12:00:00Z").toEpochMilli(), args.get("To"));
  }

  @Test
  void numericMillisecondsRemainLongAndRecentWindowIsBounded() {
    var task = obj("query", "From=1791111600000 To=1791115200000", "createdAt", "2026-10-04T14:14:32Z");
    assertEquals(1791111600000L, new ClsQueryContext(config, task).scope().get("From"));
    task.put("query", "最近2小时日志");
    var scope = new ClsQueryContext(config, task).scope();
    assertEquals(7_200_000L, (Long) scope.get("To") - (Long) scope.get("From"));
  }

  @Test
  void unresolvedQueryAndMissingRequiredArgumentsFailBeforeCall() {
    var context = new ClsQueryContext(config, obj("query", "查日志", "createdAt", "2026-10-04T14:14:32Z"));
    assertThrows(IllegalArgumentException.class, () -> context.arguments("SearchLog", obj("Query", "placeholder-query"), schema, List.of()));
    assertThrows(IllegalArgumentException.class, () -> context.arguments("TextToSearchLogQuery", obj(),
        obj("properties", obj(), "required", List.of("Text")), List.of()));
  }

  @Test
  void replannedFilterIsRetainedAfterPreviousConversionWasAlreadyQueried() {
    var context = new ClsQueryContext(config, obj("query", "查日志", "createdAt", "2026-10-04T14:14:32Z"));
    var conversion = obj("source", "TextToSearchLogQuery", "payload", obj("result",
        obj("content", List.of(obj("text", "```sql\nservice:api-gateway\n```")))));
    var evidence = List.of(conversion, obj("source", "ConvertTimeStringToTimestamp"));
    assertEquals("service:api-gateway", context.arguments("SearchLog", obj("Query", "guessed"), schema, evidence).get("Query"));
    evidence = List.of(conversion, obj("source", "SearchLog"));
    String refined = "service:inventory-service | SELECT * WHERE latency < 10 AND code > 500";
    assertEquals(refined, context.arguments("SearchLog", obj("Query", refined), schema, evidence).get("Query"));
  }
}
