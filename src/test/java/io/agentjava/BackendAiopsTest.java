package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.aiops.AlertService;
import io.agentjava.aiops.DiagnosisService;
import io.agentjava.api.ApiException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BackendAiopsTest extends BackendTestSupport {
  @Test
  void diagnosisHistoryUsesUpdateTimeDescendingAndKeepsEvidenceChronological() throws Exception {
    jobs.stop();
    var older = diag.create(alice, obj("query", "较早创建的任务"));
    var newer = diag.create(alice, obj("query", "较晚创建的任务"));
    var lastCreated = diag.create(alice, obj("query", "最后创建的任务"));
    older.put("updatedAt", "2026-10-05T00:00:00Z");
    newer.put("updatedAt", "2026-10-05T08:00:00.100+08:00");
    lastCreated.put("updatedAt", "2026-10-04T00:00:00Z");
    store.put("diagnostic", alice, "", older);
    store.put("diagnostic", alice, "", newer);
    store.put("diagnostic", alice, "", lastCreated);
    store.db.update("UPDATE resources SET created_at=? WHERE kind='diagnostic' AND id=?",
        "2026-10-01T00:00:00Z", s(older, "id"));
    store.db.update("UPDATE resources SET created_at=? WHERE kind='diagnostic' AND id=?",
        "2026-10-02T00:00:00Z", s(newer, "id"));
    store.db.update("UPDATE resources SET created_at=? WHERE kind='diagnostic' AND id=?",
        "2026-10-03T00:00:00Z", s(lastCreated, "id"));
    mvc.perform(get("/aiops/diagnostics").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].id").value(s(newer, "id")))
        .andExpect(jsonPath("$.data.items[1].id").value(s(older, "id")))
        .andExpect(jsonPath("$.data.items[2].id").value(s(lastCreated, "id")));
    store.put("evidence", alice, s(older, "id"), obj("id", "ev-first"));
    store.put("evidence", alice, s(older, "id"), obj("id", "ev-second"));
    store.db.update("UPDATE resources SET created_at=? WHERE kind='evidence' AND id=?",
        "2026-10-05T00:00:00Z", "ev-first");
    store.db.update("UPDATE resources SET created_at=? WHERE kind='evidence' AND id=?",
        "2026-10-05T00:01:00Z", "ev-second");
    assertEquals(List.of("ev-first", "ev-second"),
        maps(diag.chain(alice, s(older, "id")).get("evidence")).stream().map(e -> s(e, "id")).toList());
  }

  @Test
  void failedDiagnosisNeverCreatesCase() throws Exception {
    var d = diag.create(alice, obj("query", "诊断服务超时"));
    String task = s(d, "id");
    var j = jobs.resource(alice, task);
    store.db.update("UPDATE background_jobs SET max_attempts=1 WHERE id=?", j.get("id"));
    await(() -> s(diag.get(alice, task), "status").equals("failed"));
    assertTrue(diag.cases(alice).isEmpty());
    var reports = maps(diag.chain(alice, task).get("reports"));
    assertEquals(1, reports.size());
    assertTrue(s(reports.get(0), "content").contains("根因未确认"));
    assertTrue(Boolean.TRUE.equals(map(reports.get(0).get("payload")).get("incomplete")));
    assertThrows(ApiException.class, () -> diag.chain(bob, task));
  }

  @Test
  void successDiagnosisProvenanceAndAutomaticCase() throws Exception {
    var remote =
        obj(
            "name",
            "SearchLog",
            "description",
            "日志查询",
            "inputSchema",
            obj("type", "object", "properties", obj()),
            "connection",
            obj());
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", remote));
    when(mcp.call(anyMap(), anyMap()))
        .thenReturn(
            encode(
                obj(
                    "content",
                    List.of(
                        obj(
                            "type",
                            "text",
                            "text",
                            "[{\"message\":\"connection pool exhausted\"}]")))));
    doAnswer(
            inv -> {
              String prompt = inv.getArgument(0), input = inv.getArgument(1);
              if (prompt.contains("规划器")) {
                return input.contains("connection pool exhausted")
                    ? "{\"steps\":[]}"
                    : "{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{},\"purpose\":\"查询日志\"}]}";
              }
              return "{\"title\":\"连接池诊断\",\"content\":\"# 报告\\n"
                         + "依据真实工具边界证据确认连接池耗尽\",\"rootCause\":\"连接池耗尽\",\"summary\":\"连接池诊断\",\"remediation\":\"检查慢查询\",\"keywords\":[\"连接池\"]}";
            })
        .when(model)
        .answer(anyString(), anyString());
    doAnswer(
            inv ->
                Collections.nCopies(
                    ((List<?>) inv.getArgument(0)).size(), Collections.nCopies(1024, 0.1f)))
        .when(model)
        .embeddings(anyList());
    var task = diag.create(alice, obj("query", "连接池告警"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("succeeded"));
    await(() -> !diag.cases(alice).isEmpty());
    var chain = diag.chain(alice, id);
    assertEquals(1, maps(chain.get("reports")).size());
    assertEquals(1, maps(chain.get("reportEvidenceLinks")).size());
    assertTrue(maps(chain.get("checkpoints")).size() >= 3);
    assertTrue(maps(chain.get("steps")).stream().anyMatch(x -> s(x, "phase").equals("replanner")));
    var c = diag.cases(alice).get(0);
    assertEquals(1, ((List<?>) c.get("evidenceIds")).size());
    assertEquals(c.get("id"), diag.persistCase(alice, id).get("id"));
    assertThrows(ApiException.class, () -> diag.persistCase(bob, id));
  }

  @Test
  void emptyLogDiagnosisPersistsFailureReportAndDoesNotRetryOrCreateCase() throws Exception {
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog")));
    when(mcp.call(anyMap(), anyMap())).thenReturn(encode(obj("content", List.of(obj("text", "[]")))));
    doAnswer(inv -> maps(decode(inv.getArgument(1)).get("evidence")).stream()
        .anyMatch(e -> s(e, "kind").equals("log"))
        ? "{\"steps\":[]}"
        : "{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{}}]}")
        .when(model).answer(contains("规划器"), anyString());
    var task = diag.create(alice, obj("query", "aaa"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("failed"));
    var chain = diag.chain(alice, id);
    var report = maps(chain.get("reports")).get(0);
    assertTrue(s(report, "content").contains("没有匹配日志"));
    assertEquals(1, maps(chain.get("reportEvidenceLinks")).size());
    assertEquals(1, n(jobs.resource(alice, id).get("attempt")));
    assertTrue(diag.cases(alice).isEmpty());
    new DiagnosisService(store, jobs, model, mcp, knowledge);
    assertEquals(1, maps(diag.chain(alice, id).get("reports")).size());
    assertThrows(ApiException.class, () -> diag.persistCase(alice, id));
  }

  @Test
  void retryFailedDiagnosisExecutesFreshPlanAndRestartKeepsLatestSuccess() throws Exception {
    var retrying = new java.util.concurrent.atomic.AtomicBoolean(false);
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog")));
    when(mcp.call(anyMap(), anyMap()))
        .thenReturn(encode(obj("content", List.of(obj("text", "[]")))))
        .thenReturn(encode(obj("content", List.of(obj("text", "[{\"message\":\"recovered-log\"}]")))));
    doAnswer(inv -> {
      String prompt = inv.getArgument(0), input = inv.getArgument(1);
      if (prompt.contains("规划器")) return input.contains("recovered-log") ||
          (input.contains("\"evidence\":[") && input.contains("\"source\":\"SearchLog\"") && !retrying.get())
          ? "{\"steps\":[]}"
          : "{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{}}]}";
      return "{\"title\":\"重试诊断\",\"content\":\"# 告警分析报告\\n真实日志已保存\",\"rootCause\":\"未确认\"}";
    }).when(model).answer(anyString(), anyString());
    doAnswer(inv -> Collections.nCopies(((List<?>) inv.getArgument(0)).size(), Collections.nCopies(1024, 0.1f)))
        .when(model).embeddings(anyList());
    var task = diag.create(alice, obj("query", "诊断并重试"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("failed"));
    var previous = jobs.resource(alice, id);
    retrying.set(true);
    jobs.retry(alice, s(previous, "id"));
    await(() -> s(diag.get(alice, id), "status").equals("succeeded"));
    assertEquals(2, maps(diag.chain(alice, id).get("reports")).size());
    verify(mcp, times(2)).call(anyMap(), anyMap());
    new DiagnosisService(store, jobs, model, mcp, knowledge);
    assertEquals("succeeded", s(diag.get(alice, id), "status"));
  }

  @Test
  void unresolvedPlaceholderIsNotSentAndFailureDetailsArePersisted() throws Exception {
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog")));
    doReturn("{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{\"Query\":\"待替换为生成的CQL\"}}]}")
        .when(model).answer(contains("规划器"), anyString());
    var task = diag.create(alice, obj("query", "查日志"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("failed"));
    verify(mcp, never()).call(anyMap(), anyMap());
    var chain = diag.chain(alice, id);
    assertTrue(maps(chain.get("toolCalls")).stream().anyMatch(a -> s(a, "errorMessage").contains("占位值")));
    assertTrue(s(maps(chain.get("reports")).get(0), "content").contains("未发送查询"));
    assertTrue(s(jobs.resource(alice, id), "errorMessage").contains("占位值"));
    assertTrue(diag.cases(alice).isEmpty());
  }

  @Test
  void diagnosisKeepsSafeMcpErrorCauseInAuditAndReport() throws Exception {
    config.section("llm").put("apiKey", "test-secret-value");
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog")));
    when(mcp.call(anyMap(), anyMap())).thenThrow(new IllegalStateException("MCP 工具执行失败",
        new IllegalStateException("CLS InvalidParameter.Query test-secret-value")));
    doReturn("{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{}}]}")
        .when(model).answer(contains("规划器"), anyString());
    var task = diag.create(alice, obj("query", "查日志"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("failed"));
    String chain = encode(diag.chain(alice, id));
    assertTrue(chain.contains("InvalidParameter.Query"));
    assertTrue(chain.contains("[redacted]"));
    assertFalse(chain.contains("test-secret-value"));
    assertTrue(jobs.events(alice, s(jobs.resource(alice, id), "id"), 0).toString().contains("InvalidParameter.Query"));
  }

  @Test
  void activeAlertProtocolsAndFailure() throws Exception {
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/alerts",
        exchange -> {
          byte[] body =
              encode(
                      List.of(
                          obj(
                              "labels",
                              obj("alertname", "PoolExhausted", "service", "order"),
                              "annotations",
                              obj("summary", "连接池耗尽"),
                              "status",
                              obj("state", "active"),
                              "startsAt",
                              now()),
                          obj(
                              "labels",
                              obj("alertname", "Resolved"),
                              "status",
                              obj("state", "suppressed"))))
                  .getBytes(java.nio.charset.StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    try {
      config.data.put(
          "prometheusAlerts",
          obj(
              "sources",
              List.of(
                  obj(
                      "id",
                      "local",
                      "type",
                      "alertmanager-v2",
                      "alertsApi",
                      "http://127.0.0.1:" + server.getAddress().getPort() + "/alerts"))));
      var alerts = new AlertService(config).active();
      assertEquals(1, alerts.size());
      assertEquals("PoolExhausted", alerts.get(0).get("alertName"));
    } finally {
      server.stop(0);
    }
    assertThrows(ApiException.class, () -> new AlertService(config).active());
  }

  @Test
  void reportFailureFallsBackToActualEvidenceWithUnknownRootCause() throws Exception {
    var remote =
        obj(
            "name",
            "SearchLog",
            "description",
            "日志",
            "inputSchema",
            obj("type", "object", "properties", obj()),
            "connection",
            obj());
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", remote));
    when(mcp.call(anyMap(), anyMap()))
        .thenReturn(
            encode(
                obj(
                    "content",
                    List.of(obj("type", "text", "text", "[{\"message\":\"observed error\"}]")))));
    doAnswer(
            inv -> {
              String prompt = inv.getArgument(0), input = inv.getArgument(1);
              if (prompt.contains("规划器"))
                return input.contains("observed error")
                    ? "{\"steps\":[]}"
                    : "{\"steps\":[{\"tool\":\"SearchLog\",\"arguments\":{},\"purpose\":\"只读日志\"}]}";
              throw new IllegalStateException("报告模型不可用");
            })
        .when(model)
        .answer(anyString(), anyString());
    doAnswer(
            inv ->
                Collections.nCopies(
                    ((List<?>) inv.getArgument(0)).size(), Collections.nCopies(1024, 0.1f)))
        .when(model)
        .embeddings(anyList());
    var task = diag.create(alice, obj("query", "诊断开发告警"));
    await(() -> s(diag.get(alice, s(task, "id")), "status").equals("succeeded"));
    var report = store.list("report", alice, s(task, "id")).get(0);
    assertEquals("未确认", s(map(report.get("payload")), "rootCause"));
    assertTrue(s(report, "content").contains("observed error"));
    assertTrue(s(report, "content").contains("## 结论"));
    assertEquals(1, ((List<?>) report.get("evidenceIds")).size());
  }

  @Test
  void successfulJobStatusAndAutoCaseRecoverAcrossRestartWindow() throws Exception {
    jobs.handlers.remove("aiops_diagnosis");
    String task = "restart_diagnostic";
    store.put("diagnostic", alice, "", obj("id", task, "status", "running", "inputPayload", obj()));
    store.put(
        "report",
        alice,
        task,
        obj(
            "id",
            "restart_report",
            "title",
            "真实已保存报告",
            "content",
            "# 告警分析报告\n\n仅列已保存事实",
            "payload",
            obj("rootCause", "未确认"),
            "evidenceIds",
            List.of()));
    var job = jobs.enqueue(alice, "aiops_diagnosis", task, obj(), null);
    store.db.update(
        "UPDATE background_jobs SET status='succeeded',completed_at=? WHERE id=?",
        now(),
        job.get("id"));
    doAnswer(
            inv ->
                Collections.nCopies(
                    ((List<?>) inv.getArgument(0)).size(), Collections.nCopies(1024, 0.1f)))
        .when(model)
        .embeddings(anyList());
    var restored = new DiagnosisService(store, jobs, model, mcp, knowledge);
    await(() -> !restored.cases(alice).isEmpty());
    assertEquals("succeeded", s(restored.get(alice, task), "status"));
    assertTrue(((List<?>) restored.cases(alice).get(0).get("evidenceIds")).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"succeeded", "failed", "cancelled"})
  void terminalDiagnosisReplayRestoresActualTimeAndKeepsHistoryOrder(String status) {
    jobs.stop();
    var old = diag.create(alice, obj("query", "历史任务"));
    var recent = diag.create(alice, obj("query", "较新任务"));
    String oldId = s(old, "id"), recentId = s(recent, "id");
    String oldTime = "2026-10-04T14:15:39.012759Z";
    String recentTime = "2026-10-04T17:35:57.854423Z";
    String created = s(old, "createdAt");
    // Existing case records prevent unrelated case indexing during replay.
    store.put("case", alice, oldId, obj("id", "old-case"));
    store.put("case", alice, recentId, obj("id", "recent-case"));
    store.db.update("UPDATE background_jobs SET status=?,updated_at=?,completed_at=? WHERE resource_id=?",
        status, oldTime, oldTime, oldId);
    store.db.update("UPDATE background_jobs SET status=?,updated_at=?,completed_at=? WHERE resource_id=?",
        status, recentTime, recentTime, recentId);
    old.put("updatedAt", "2026-10-04T17:44:24.999Z");
    store.put("diagnostic", alice, "", old);
    for (int restart = 0; restart < 2; restart++) {
      var restored = new DiagnosisService(store, jobs, model, mcp, knowledge);
      assertEquals(oldTime, s(restored.get(alice, oldId), "updatedAt"));
      assertEquals(oldTime, s(restored.get(alice, oldId), "completedAt"));
      assertEquals(created, s(restored.get(alice, oldId), "createdAt"));
      assertEquals(recentTime, s(restored.get(alice, recentId), "updatedAt"));
      assertEquals(
          List.of(recentId, oldId),
          maps(restored.list(alice, 50, 0).get("items")).stream().map(t -> s(t, "id")).toList());
    }
  }

  @Test
  void clsQueryErrorIsRepairedEvenAfterLastReplanAndFailureRemainsInReport() throws Exception {
    String bad = "service:inventory-service | SELECT date_format(__TIMESTAMP__, '%H:%i') AS minute, count(*) AS cnt GROUP BY minute";
    String fixed = "service:inventory-service | SELECT date_format(from_unixtime(__TIMESTAMP__/1000.0, 'Asia/Shanghai'), '%H:%i') AS minute, count(*) AS cnt GROUP BY minute";
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog", "inputSchema", obj())));
    when(mcp.call(anyMap(), anyMap())).thenAnswer(inv -> {
      String query = s(inv.getArgument(1), "Query");
      if (query.equals(bad)) throw new IllegalStateException("QueryError: Unexpected parameters (bigint, varchar) for function date_format");
      return encode(obj("content", List.of(obj("text", query.equals(fixed)
          ? "[\"{\\\"minute\\\":\\\"22:14\\\",\\\"cnt\\\":3}\"]"
          : "[{\"message\":\"observed inventory lock error\"}]"))));
    });
    AtomicInteger plans = new AtomicInteger();
    doAnswer(inv -> {
      String prompt = inv.getArgument(0);
      if (prompt.contains("修正器")) return encode(obj("arguments", obj("Query", fixed), "purpose", "转换毫秒整数时间戳"));
      if (prompt.contains("规划器")) return encode(obj("steps", List.of(obj("tool", "SearchLog", "arguments", obj("Query", plans.incrementAndGet() == 3 ? bad : "service:inventory-service | SELECT *")))));
      return encode(obj("title", "真实日志诊断", "content", "# 告警分析报告\n已取得真实日志", "rootCause", "未确认"));
    }).when(model).answer(anyString(), anyString());
    doAnswer(inv -> Collections.nCopies(((List<?>) inv.getArgument(0)).size(), Collections.nCopies(1024, 0.1f)))
        .when(model).embeddings(anyList());
    var task = diag.create(alice, obj("query", "检查库存异常及时间分布"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("succeeded"));
    verify(mcp).call(anyMap(), argThat(args -> s(args, "Query").equals(fixed)));
    var chain = diag.chain(alice, id);
    assertEquals(4, maps(chain.get("toolCalls")).stream().filter(a -> s(a, "toolName").equals("SearchLog")).count());
    assertEquals(3, maps(chain.get("reportEvidenceLinks")).size());
    var report = maps(chain.get("reports")).get(0);
    assertTrue(s(report, "content").contains("查询失败与分析限制"));
    assertTrue(s(report, "content").contains("QueryError"));
    assertEquals(1, ((List<?>) map(report.get("payload")).get("failedToolCallIds")).size());
  }

  @Test
  void clsQueryRepairCannotBroadenOriginalSearchFilter() throws Exception {
    String bad = "service:inventory-service | SELECT date_format(__TIMESTAMP__, '%H:%i')";
    when(mcp.tools(alice)).thenReturn(Map.of("SearchLog", obj("name", "SearchLog", "inputSchema", obj())));
    when(mcp.call(anyMap(), anyMap())).thenThrow(new IllegalStateException("QueryError: date_format requires timestamp"));
    doAnswer(inv -> {
      String prompt = inv.getArgument(0);
      if (prompt.contains("修正器")) return encode(obj("arguments", obj("Query", "* | SELECT count(*)")));
      return encode(obj("steps", List.of(obj("tool", "SearchLog", "arguments", obj("Query", bad)))));
    }).when(model).answer(anyString(), anyString());
    var task = diag.create(alice, obj("query", "验证库存查询修正"));
    String id = s(task, "id");
    await(() -> s(diag.get(alice, id), "status").equals("failed"));
    verify(mcp, never()).call(anyMap(), argThat(args -> s(args, "Query").startsWith("*")));
    var chain = diag.chain(alice, id);
    assertTrue(maps(chain.get("steps")).stream().anyMatch(step ->
        s(step, "status").equals("failed") && s(map(step.get("payload")), "error").contains("原始检索条件")));
    assertEquals(0, maps(chain.get("evidence")).size());
    assertEquals(1, maps(chain.get("reports")).size());
  }

  @Test
  void diagnosisHistoryPaginatesWithoutReportPayloads() throws Exception {
    for (int i = 1; i <= 3; i++)
      store.put(
          "diagnostic",
          alice,
          "",
          obj(
              "id", "diag_page_" + i,
              "ownerUserId", alice,
              "query", "分页任务" + i,
              "status", "accepted",
              "createdAt", "2026-10-0" + i + "T00:00:00Z",
              "updatedAt", "2026-10-0" + i + "T00:00:00Z",
              "completedAt", null));
    mvc.perform(
            get("/aiops/diagnostics?limit=2&offset=0")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(2))
        .andExpect(jsonPath("$.data.items[0].id").value("diag_page_3"))
        .andExpect(jsonPath("$.data.items[1].id").value("diag_page_2"))
        .andExpect(jsonPath("$.data.hasMore").value(true))
        .andExpect(jsonPath("$.data.nextOffset").value(2))
        .andExpect(jsonPath("$.data.items[0].reports").doesNotExist());
    mvc.perform(
            get("/aiops/diagnostics?limit=2&offset=2")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value("diag_page_1"))
        .andExpect(jsonPath("$.data.hasMore").value(false));
  }

  @Test
  void diagnosticArchiveIsReversibleOwnerScopedAndFiltersLists() {
    var active = diagnosticRow(alice, "diag_archive_active", "succeeded", "2026-12-10T00:00:00Z");
    var archived = diagnosticRow(alice, "diag_archive_old", "failed", "2026-12-09T00:00:00Z");
    var running = diagnosticRow(alice, "diag_archive_running", "running", "2026-12-11T00:00:00Z");
    store.put("case", alice, s(archived, "id"), caseRow(s(archived, "id")));

    String archivedAt = s(diag.archive(alice, s(archived, "id"), true), "archivedAt");
    assertFalse(archivedAt.isBlank());
    assertEquals(archivedAt, s(store.get("case", alice, "case_" + s(archived, "id")), "archivedAt"));
    assertEquals(archivedAt, s(diag.archive(alice, s(archived, "id"), true), "archivedAt"));

    var visible = maps(diag.list(alice, 50, 0).get("items"));
    assertTrue(visible.stream().noneMatch(x -> s(x, "id").equals(s(archived, "id"))));
    assertTrue(
        maps(diag.list(alice, 50, 0, true).get("items")).stream()
            .anyMatch(x -> s(x, "id").equals(s(archived, "id"))));
    assertTrue(diag.cases(alice).isEmpty());
    assertEquals(1, diag.cases(alice, true).size());

    diag.archive(alice, s(archived, "id"), false);
    assertTrue(s(store.get("case", alice, "case_" + s(archived, "id")), "archivedAt").isBlank());
    assertEquals(1, diag.cases(alice).size());

    assertEquals(
        "BUSINESS_CONFLICT",
        assertThrows(ApiException.class, () -> diag.archive(alice, s(running, "id"), true)).code);
    assertEquals(
        "AUTH_FORBIDDEN",
        assertThrows(ApiException.class, () -> diag.archive(bob, s(active, "id"), true)).code);
  }

  @Test
  void diagnosticArchiveHttpIsOwnerScopedAndIdempotent() throws Exception {
    var terminal = diagnosticRow(alice, "diag_http_archive", "succeeded", "2026-12-10T00:00:00Z");
    var running = diagnosticRow(alice, "diag_http_running", "running", "2026-12-11T00:00:00Z");
    store.put("case", alice, s(terminal, "id"), caseRow(s(terminal, "id")));

    mvc.perform(
            post("/aiops/diagnostics/" + s(terminal, "id") + ":archive")
                .header("Authorization", "Bearer " + btoken))
        .andExpect(status().isForbidden());
    mvc.perform(post("/aiops/diagnostics/" + s(terminal, "id") + ":archive"))
        .andExpect(status().isUnauthorized());

    var first =
        mvc.perform(
                post("/aiops/diagnostics/" + s(terminal, "id") + ":archive")
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.archivedAt").isString())
            .andReturn();
    String archivedAt =
        s(map(decode(first.getResponse().getContentAsString()).get("data")), "archivedAt");
    mvc.perform(
            post("/aiops/diagnostics/" + s(terminal, "id") + ":archive")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.archivedAt").value(archivedAt));

    var defaultList =
        mvc.perform(get("/aiops/diagnostics").header("Authorization", "Bearer " + token))
            .andReturn();
    assertTrue(
        maps(map(decode(defaultList.getResponse().getContentAsString()).get("data")).get("items"))
            .stream()
            .noneMatch(x -> s(x, "id").equals(s(terminal, "id"))));
    var archivedList =
        mvc.perform(
                get("/aiops/diagnostics?includeArchived=true")
                    .header("Authorization", "Bearer " + token))
            .andReturn();
    assertTrue(
        maps(map(decode(archivedList.getResponse().getContentAsString()).get("data")).get("items"))
            .stream()
            .anyMatch(x -> s(x, "id").equals(s(terminal, "id"))));

    var defaultCases =
        mvc.perform(
                get("/aiops/diagnostic-cases").header("Authorization", "Bearer " + token))
            .andReturn();
    assertTrue(
        maps(map(decode(defaultCases.getResponse().getContentAsString()).get("data")).get("items"))
            .isEmpty());
    var archivedCases =
        mvc.perform(
                get("/aiops/diagnostic-cases?includeArchived=true")
                    .header("Authorization", "Bearer " + token))
            .andReturn();
    assertEquals(
        1,
        maps(map(decode(archivedCases.getResponse().getContentAsString()).get("data")).get("items"))
            .size());

    mvc.perform(
            post("/aiops/diagnostics/" + s(terminal, "id") + ":unarchive")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.archivedAt").value(org.hamcrest.Matchers.nullValue()));
    mvc.perform(
            post("/aiops/diagnostics/" + s(running, "id") + ":archive")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict());
  }

  @Test
  void archivedDiagnosticCaseTaskInheritsArchivedAt() {
    jobs.stop();
    String task = "diag_case_late";
    store.put(
        "diagnostic",
        alice,
        "",
        obj(
            "id", task,
            "query", "归档后案例任务",
            "status", "succeeded",
            "inputPayload", obj(),
            "resultPayload", obj(),
            "createdAt", now(),
            "updatedAt", now(),
            "completedAt", now()));
    store.put(
        "report",
        alice,
        task,
        obj(
            "id", "report_late",
            "title", "归档案例报告",
            "content", "报告正文",
            "payload", obj("keywords", List.of(), "rootCause", "未确认", "remediation", "", "summary", "摘要"),
            "evidenceIds", List.of(),
            "createdAt", now()));
    String archivedAt = s(diag.archive(alice, task, true), "archivedAt");
    assertEquals(archivedAt, s(diag.persistCase(alice, task), "archivedAt"));
  }

  @Test
  void diagnosticDeleteSoftDeletesAndFiltersLists() {
    var terminal = diagnosticRow(alice, "diag_delete_terminal", "succeeded", "2026-12-10T00:00:00Z");
    var archived = diagnosticRow(alice, "diag_delete_archived", "failed", "2026-12-09T00:00:00Z");
    var running = diagnosticRow(alice, "diag_delete_running", "running", "2026-12-11T00:00:00Z");
    store.put("case", alice, s(terminal, "id"), caseRow(s(terminal, "id")));
    diag.archive(alice, s(archived, "id"), true);

    String deletedAt = s(diag.delete(alice, s(terminal, "id")), "deletedAt");
    assertFalse(deletedAt.isBlank());
    assertEquals(deletedAt, s(store.get("case", alice, "case_" + s(terminal, "id")), "deletedAt"));
    assertEquals(deletedAt, s(diag.delete(alice, s(terminal, "id")), "deletedAt"));

    assertTrue(
        maps(diag.list(alice, 50, 0).get("items")).stream()
            .noneMatch(x -> s(x, "id").equals(s(terminal, "id"))));
    assertTrue(
        maps(diag.list(alice, 50, 0, true).get("items")).stream()
            .noneMatch(x -> s(x, "id").equals(s(terminal, "id"))));
    assertTrue(diag.cases(alice).isEmpty());
    assertTrue(diag.cases(alice, true).isEmpty());

    assertEquals(
        "BUSINESS_NOT_FOUND",
        assertThrows(ApiException.class, () -> diag.get(alice, s(terminal, "id"))).code);
    assertEquals(
        "BUSINESS_NOT_FOUND",
        assertThrows(ApiException.class, () -> diag.chain(alice, s(terminal, "id"))).code);
    assertEquals(
        "BUSINESS_NOT_FOUND",
        assertThrows(ApiException.class, () -> diag.archive(alice, s(terminal, "id"), true)).code);
    assertEquals(
        "BUSINESS_NOT_FOUND",
        assertThrows(ApiException.class, () -> diag.archive(alice, s(terminal, "id"), false)).code);
    assertEquals(
        "BUSINESS_CONFLICT",
        assertThrows(ApiException.class, () -> diag.delete(alice, s(running, "id"))).code);
    assertEquals(
        "AUTH_FORBIDDEN",
        assertThrows(ApiException.class, () -> diag.delete(bob, s(archived, "id"))).code);

    assertFalse(s(diag.delete(alice, s(archived, "id")), "deletedAt").isBlank());
    assertTrue(
        maps(diag.list(alice, 50, 0, true).get("items")).stream()
            .noneMatch(x -> s(x, "id").equals(s(archived, "id"))));
  }

  @Test
  void diagnosticDeleteHttpIsOwnerScopedAndHidesDetail() throws Exception {
    var terminal = diagnosticRow(alice, "diag_http_delete", "succeeded", "2026-12-10T00:00:00Z");
    var running =
        diagnosticRow(alice, "diag_http_delete_running", "running", "2026-12-11T00:00:00Z");
    store.put("case", alice, s(terminal, "id"), caseRow(s(terminal, "id")));

    mvc.perform(delete("/aiops/diagnostics/" + s(terminal, "id")))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            delete("/aiops/diagnostics/" + s(terminal, "id"))
                .header("Authorization", "Bearer " + btoken))
        .andExpect(status().isForbidden());

    var first =
        mvc.perform(
                delete("/aiops/diagnostics/" + s(terminal, "id"))
                    .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deletedAt").isString())
            .andReturn();
    String deletedAt =
        s(map(decode(first.getResponse().getContentAsString()).get("data")), "deletedAt");
    mvc.perform(
            delete("/aiops/diagnostics/" + s(terminal, "id"))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.deletedAt").value(deletedAt));

    mvc.perform(
            get("/aiops/diagnostics/" + s(terminal, "id"))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/aiops/diagnostics/" + s(terminal, "id") + "/evidence-chain")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/aiops/diagnostics/" + s(terminal, "id") + ":archive")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
    mvc.perform(
            delete("/aiops/diagnostics/" + s(running, "id"))
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict());
  }

  @Test
  void deletedDiagnosticCaseTaskInheritsDeletedAt() {
    jobs.stop();
    String task = "diag_case_deleted_late";
    store.put(
        "diagnostic",
        alice,
        "",
        obj(
            "id", task,
            "query", "删除后案例任务",
            "status", "succeeded",
            "inputPayload", obj(),
            "resultPayload", obj(),
            "createdAt", now(),
            "updatedAt", now(),
            "completedAt", now()));
    store.put(
        "report",
        alice,
        task,
        obj(
            "id", "report_deleted_late",
            "title", "删除案例报告",
            "content", "报告正文",
            "payload", obj("keywords", List.of(), "rootCause", "未确认", "remediation", "", "summary", "摘要"),
            "evidenceIds", List.of(),
            "createdAt", now()));
    String deletedAt = s(diag.delete(alice, task), "deletedAt");
    var created = diag.persistCase(alice, task);
    assertEquals(deletedAt, s(created, "deletedAt"));
    assertNotNull(store.get("document", alice, s(created, "documentId")));
    assertTrue(diag.cases(alice, true).isEmpty());
  }

  private Map<String, Object> diagnosticRow(
      String owner, String id, String status, String updatedAt) {
    return store.put(
        "diagnostic",
        owner,
        "",
        obj(
            "id", id,
            "query", "归档测试",
            "status", status,
            "inputPayload", obj(),
            "resultPayload", obj(),
            "createdAt", updatedAt,
            "updatedAt", updatedAt,
            "completedAt", null));
  }

  private Map<String, Object> caseRow(String task) {
    return obj(
        "id", "case_" + task,
        "taskId", task,
        "reportId", "report_" + task,
        "documentId", "doc_" + task,
        "indexTaskId", "index_" + task,
        "alertName", "归档案例",
        "service", "checkout",
        "keywords", List.of(),
        "rootCause", "",
        "remediation", "",
        "summary", "",
        "evidenceIds", List.of(),
        "createdAt", now());
  }
}
