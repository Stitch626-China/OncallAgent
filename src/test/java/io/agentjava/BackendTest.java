package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.agent.*;
import io.agentjava.aiops.*;
import io.agentjava.api.*;
import io.agentjava.auth.*;
import io.agentjava.config.*;
import io.agentjava.feedback.*;
import io.agentjava.jobs.*;
import io.agentjava.knowledge.*;
import io.agentjava.mcp.*;
import io.agentjava.model.*;
import io.agentjava.store.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BackendTest {
  @TempDir Path root;
  ProjectConfig config;
  Store store;
  AuthService auth;
  JobRuntime jobs;
  QwenProvider model;
  VectorStore vector;
  McpService mcp;
  KnowledgeService knowledge;
  ChatService chat;
  AssetService assets;
  DiagnosisService diag;
  FeedbackService feedback;
  MockMvc mvc;
  String alice, bob, token, btoken;

  @BeforeEach
  void setup() throws Exception {
    Files.createDirectories(root.resolve("config"));
    Files.writeString(
        root.resolve("config/project.json"),
        encode(
            obj(
                "backend",
                obj("memoryDatabaseUrl", "jdbc:sqlite:./test.db"),
                "llm",
                obj(
                    "chatModel",
                    "test",
                    "modelCapabilities",
                    obj("test", obj("contextWindowTokens", 10000))))));
    Files.writeString(root.resolve("config/user.project.json"), "{}");
    config = new ProjectConfig(root);
    store = new Store(config);
    auth = new AuthService(store, config);
    var a =
        auth.register(
            obj("email", "alice@example.test", "displayName", "Alice", "password", "TestPass123!"));
    alice = s(map(a.get("user")), "id");
    token = s(a, "accessToken");
    var b =
        auth.register(
            obj("email", "bob@example.test", "displayName", "Bob", "password", "TestPass123!"));
    bob = s(map(b.get("user")), "id");
    btoken = s(b, "accessToken");
    jobs = new JobRuntime(store);
    model =
        mock(
            QwenProvider.class,
            withSettings().useConstructor(config).defaultAnswer(CALLS_REAL_METHODS));
    doReturn(mock(io.agentscope.extensions.model.openai.OpenAIChatModel.class)).when(model).model();
    doReturn("持久摘要：Alice使用Java").when(model).answer(anyString(), anyString());
    vector = mock(VectorStore.class);
    mcp = mock(McpService.class);
    when(mcp.tools(anyString())).thenReturn(Map.of());
    knowledge = new KnowledgeService(store, vector, model, jobs);
    assets = new AssetService(store);
    chat = new ChatService(store, model, knowledge, mcp, assets);
    diag = new DiagnosisService(store, jobs, model, mcp, knowledge);
    feedback = new FeedbackService(store);
    var filter = new RequestFilter(auth);
    mvc =
        MockMvcBuilders.standaloneSetup(
                new ApiController(
                    store,
                    auth,
                    config,
                    model,
                    jobs,
                    knowledge,
                    chat,
                    assets,
                    mcp,
                    diag,
                    new AlertService(config),
                    feedback,
                    filter))
            .setControllerAdvice(new ApiErrorAdvice())
            .addFilters(filter)
            .build();
  }

  @AfterEach
  void cleanup() {
    jobs.stop();
  }

  @Test
  void authHashRevocationAndEnvelope() throws Exception {
    assertEquals(alice, s(auth.current(token), "id"));
    assertEquals("business", Protocol.error("CHAT_CONTEXT_LIMIT_REACHED").get("category"));
    assertThrows(
        ApiException.class,
        () -> auth.login(obj("email", "alice@example.test", "password", "bad")));
    String saved =
        store.db.queryForObject("SELECT password_hash FROM users WHERE id=?", String.class, alice);
    assertFalse(saved.contains("TestPass123"));
    assertTrue(saved.contains(":"));
    assertFalse(
        store
            .db
            .queryForObject(
                "SELECT token_hash FROM auth_sessions WHERE user_id=?", String.class, alice)
            .contains(token));
    mvc.perform(get("/chat/sessions"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.httpStatus").value(401))
        .andExpect(header().exists("X-Request-ID"));
    auth.logout(token);
    assertThrows(ApiException.class, () -> auth.current(token));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "chat",
        "message",
        "prompt",
        "skill",
        "document",
        "index",
        "mcp",
        "diagnostic",
        "step",
        "evidence",
        "report",
        "report_evidence",
        "checkpoint",
        "case",
        "feedback",
        "audit",
        "diagnostic_state"
      })
  void allResourcesOwnerIsolation(String kind) {
    var resource = obj("id", id(kind));
    store.put(kind, alice, "parent", resource);
    assertEquals(alice, s(store.get(kind, alice, s(resource, "id")), "ownerUserId"));
    assertThrows(ApiException.class, () -> store.get(kind, bob, s(resource, "id")));
    assertTrue(store.list(kind, bob, null).isEmpty());
    assertThrows(ApiException.class, () -> store.delete(kind, bob, s(resource, "id")));
    assertNotNull(store.get(kind, alice, s(resource, "id")));
  }

  @Test
  void sqlMigrationRestartAndPersistence() {
    store.put("evidence", alice, "task", obj("id", "ev-persistent", "summary", "真实证据"));
    Store again = new Store(config);
    assertEquals("真实证据", s(again.get("evidence", alice, "ev-persistent"), "summary"));
    assertEquals(
        5, again.db.queryForObject("SELECT count(*) FROM schema_migrations", Integer.class));
  }

  @Test
  void knowledgeListUsesUploadTimeDescendingRegardlessOfUpdates() throws Exception {
    String kb = "kb_" + alice;
    store.put("document", alice, kb, obj("id", "old-doc", "status", "ready",
        "uploadedAt", "2026-10-04T00:00:00Z", "updatedAt", "2026-10-06T00:00:00Z"));
    store.put("document", alice, kb, obj("id", "new-doc", "status", "ready",
        "uploadedAt", "2026-10-05T08:00:00.100+08:00", "updatedAt", "2026-10-05T00:00:00Z"));
    store.put("document", alice, kb, obj("id", "deleted-doc", "status", "deleted",
        "uploadedAt", "2026-10-07T00:00:00Z"));
    mvc.perform(get("/knowledge-bases/" + kb + "/documents").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(2))
        .andExpect(jsonPath("$.data.items[0].id").value("new-doc"))
        .andExpect(jsonPath("$.data.items[1].id").value("old-doc"));
  }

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
  void jsonDeepMergeNoEnvironmentSource() {
    assertEquals(
        encode(obj("a", obj("b", 1, "c", 3))),
        encode(ProjectConfig.merge(obj("a", obj("b", 1, "c", 2)), obj("a", obj("c", 3)))));
  }

  @Test
  void documentPolicyAndChunking() {
    String kb = "kb_" + alice;
    var d =
        map(
            knowledge
                .upload(
                    alice,
                    kb,
                    "one.md",
                    "text/markdown",
                    "# 章节\n\nJava知识\n\n中文证据".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    obj("strategy", "paragraph"),
                    false,
                    obj())
                .get("document"));
    assertThrows(ApiException.class, () -> knowledge.get(bob, kb, s(d, "id")));
    assertThrows(
        ApiException.class,
        () ->
            knowledge.upload(
                alice,
                kb,
                "bad.txt",
                "text/plain",
                new byte[] {1},
                obj("strategy", "paragraph"),
                false,
                obj()));
    assertThrows(
        ApiException.class,
        () ->
            knowledge.upload(
                alice,
                kb,
                "one.md",
                "text/markdown",
                "new".getBytes(),
                obj("strategy", "paragraph"),
                false,
                obj()));
    assertThrows(
        ApiException.class,
        () -> DocumentSplitter.validate(obj("strategy", "paragraph", "maxCharacters", 100)));
    assertThrows(
        ApiException.class,
        () ->
            DocumentSplitter.validate(
                obj(
                    "strategy",
                    "fixed-character",
                    "maxCharacters",
                    100,
                    "overlapCharacters",
                    100)));
    var chunks =
        DocumentSplitter.split(
            "😀".repeat(210),
            obj("strategy", "fixed-character", "maxCharacters", 100, "overlapCharacters", 10));
    assertEquals(3, chunks.size());
    assertEquals(100, chunks.get(0).codePointCount(0, chunks.get(0).length()));
    assertEquals(1, n(knowledge.preview(alice, kb, s(d, "id")).get("totalChunks")));
  }

  @Test
  void vectorFilterEscapesAndRejectsWrongKnowledgeBase() {
    String f = VectorStore.scope("a\"b", "kb_a\"b");
    assertTrue(f.contains("tenantId"));
    assertTrue(f.contains("ownerUserId"));
    assertTrue(f.contains("a\\\"b"));
    assertThrows(IllegalArgumentException.class, () -> VectorStore.scope(alice, "kb_" + bob));
  }

  @Test
  void positiveBm25Idf() {
    var ranks =
        KnowledgeService.bm25(
            "Java",
            List.of(obj("id", "a", "content", "Java Java"), obj("id", "b", "content", "Java")));
    assertEquals(2, ranks.size());
    assertTrue(((Number) ranks.get(0).get("score")).doubleValue() > 0);
  }

  @Test
  void chatPersistMemoryDoesNotDeleteHistory() throws Exception {
    String id = s(chat.create(alice, obj()), "id");
    for (int i = 0; i < 10; i++)
      chat.append(alice, id, i % 2 == 0 ? "user" : "assistant", "Java 第" + i + "轮", obj());
    assertEquals(10, chat.messages(alice, id).size());
    var compact = chat.compact(alice, id);
    assertEquals(4, n(map(compact.get("memory")).get("compactedMessageCount")));
    assertEquals(10, chat.messages(alice, id).size());
    assertThrows(ApiException.class, () -> chat.detail(bob, id));
    mvc.perform(
            put("/chat/sessions/" + id + "/memory")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"mode\":\"manual\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.memory.mode").value("manual"));
    assertEquals(10, n(chat.clear(alice, id, false).get("deletedMessages")));
    assertEquals(0, chat.messages(alice, id).size());
  }

  @Test
  void skillProgressiveLoadingAndFeedbackScope() {
    var skill =
        assets.skill(
            alice,
            "SKILL.md",
            "---\nname: java-check\ndescription: 验收知识\n---\n\nSECRET_SKILL_BODY");
    var c = assets.configuration(alice);
    assets.select(
        alice,
        obj(
            "systemPromptId",
            map(c.get("selection")).get("systemPromptId"),
            "skillIds",
            List.of(skill.get("id"))));
    assertFalse(assets.system(alice).contains("SECRET_SKILL_BODY"));
    assertTrue(assets.load(alice, "java-check").contains("SECRET_SKILL_BODY"));
    assertThrows(ApiException.class, () -> assets.load(bob, s(skill, "id")));
    String sid = s(chat.create(alice, obj()), "id");
    var msg =
        map(
            chat.append(
                    alice, sid, "assistant", "回答", obj("citations", List.of(obj("id", "source-1"))))
                .get("message"));
    var f =
        feedback.upsert(
            alice,
            obj(
                "targetType",
                "citation",
                "targetId",
                msg.get("id"),
                "subjectId",
                "source-1",
                "rating",
                "positive"));
    var updated =
        feedback.upsert(
            alice,
            obj(
                "targetType",
                "citation",
                "targetId",
                msg.get("id"),
                "subjectId",
                "source-1",
                "rating",
                "negative"));
    assertEquals(f.get("id"), updated.get("id"));
    assertThrows(
        ApiException.class,
        () ->
            feedback.upsert(
                bob,
                obj(
                    "targetType",
                    "chat_message",
                    "targetId",
                    msg.get("id"),
                    "rating",
                    "positive")));
    assertThrows(
        ApiException.class,
        () ->
            feedback.upsert(
                alice,
                obj(
                    "targetType",
                    "citation",
                    "targetId",
                    msg.get("id"),
                    "subjectId",
                    "invented",
                    "rating",
                    "positive")));
  }

  @Test
  void durableJobsRetryCancelAndRecovery() throws Exception {
    AtomicInteger attempts = new AtomicInteger();
    jobs.handlers.put(
        "test",
        (j, e) -> {
          if (attempts.incrementAndGet() == 1) throw new IllegalStateException();
          e.emit(Protocol.event("aiops", "complete", obj()));
        });
    var j = jobs.enqueue(alice, "test", "resource", obj(), null);
    String id = s(j, "id");
    await(() -> s(jobs.get(alice, id), "status").equals("succeeded"));
    assertEquals(2, attempts.get());
    assertEquals(1, jobs.events(alice, id, 0).size());
    assertTrue(jobs.events(alice, id, 1).isEmpty());
    assertThrows(ApiException.class, () -> jobs.get(bob, id));
    var waiting = jobs.enqueue(alice, "unregistered", "wait", obj(), null);
    jobs.cancel(alice, s(waiting, "id"));
    assertEquals("cancelled", s(jobs.get(alice, s(waiting, "id")), "status"));
    assertEquals("queued", s(jobs.retry(alice, s(waiting, "id")), "status"));
    var abandoned = jobs.enqueue(alice, "test", "recovered", obj(), null);
    store.db.update(
        "UPDATE background_jobs SET status='running',lease_owner='dead',lease_expires_at=? WHERE"
            + " id=?",
        Instant.now().minusSeconds(1).toString(),
        abandoned.get("id"));
    await(() -> s(jobs.get(alice, s(abandoned, "id")), "status").equals("succeeded"));
  }

  @Test
  void manualEventCleanupIsOwnerScopedAndKeepsJobRows() {
    jobs.stop();
    var old = jobs.enqueue(alice, "unregistered", "old", obj(), null);
    var recent = jobs.enqueue(alice, "unregistered", "recent", obj(), null);
    var running = jobs.enqueue(alice, "unregistered", "running", obj(), null);
    var foreign = jobs.enqueue(bob, "unregistered", "old", obj(), null);
    for (var j : List.of(old, recent, running, foreign))
      jobs.append(j, Protocol.event("aiops", "complete", obj()));
    String tenDaysAgo = Instant.now().minus(Duration.ofDays(10)).toString();
    store.db.update(
        "UPDATE background_jobs SET status='succeeded',completed_at=? WHERE id=?",
        tenDaysAgo,
        old.get("id"));
    store.db.update(
        "UPDATE background_jobs SET status='failed',completed_at=? WHERE id=?",
        Instant.now().minus(Duration.ofDays(1)).toString(),
        recent.get("id"));
    store.db.update(
        "UPDATE background_jobs SET status='running' WHERE id=?", running.get("id"));
    store.db.update(
        "UPDATE background_jobs SET status='succeeded',completed_at=? WHERE id=?",
        tenDaysAgo,
        foreign.get("id"));

    var preview = jobs.cleanupEvents(alice, 5, true);
    assertEquals(1, ((Number) preview.get("matchedJobs")).intValue());
    assertEquals(1L, ((Number) preview.get("matchedEvents")).longValue());
    assertTrue(((Number) preview.get("estimatedBytes")).longValue() > 0);
    assertEquals(false, preview.get("deleted"));
    assertEquals(1, jobs.events(alice, s(old, "id"), 0).size());

    var applied = jobs.cleanupEvents(alice, 5, false);
    assertEquals(true, applied.get("deleted"));
    assertTrue(jobs.events(alice, s(old, "id"), 0).isEmpty());
    assertEquals(1, jobs.events(alice, s(recent, "id"), 0).size());
    assertEquals(1, jobs.events(alice, s(running, "id"), 0).size());
    assertEquals(1, jobs.events(bob, s(foreign, "id"), 0).size());
    assertNotNull(jobs.get(alice, s(old, "id")));

    assertEquals(
        "VALIDATION_INVALID_ARGUMENT",
        assertThrows(ApiException.class, () -> jobs.cleanupEvents(alice, 0, true)).code);
    assertEquals(
        "VALIDATION_INVALID_ARGUMENT",
        assertThrows(ApiException.class, () -> jobs.cleanupEvents(alice, 3651, true)).code);
  }

  @Test
  void manualEventCleanupHttpRequiresOwnerAndConfirm() throws Exception {
    jobs.stop();
    var job = jobs.enqueue(alice, "unregistered", "http", obj(), null);
    jobs.append(job, Protocol.event("aiops", "complete", obj()));
    String tenDaysAgo = Instant.now().minus(Duration.ofDays(10)).toString();
    store.db.update(
        "UPDATE background_jobs SET status='succeeded',completed_at=? WHERE id=?",
        tenDaysAgo,
        job.get("id"));

    mvc.perform(
            post("/maintenance/events:cleanup")
                .header("Authorization", "Bearer " + btoken)
                .contentType("application/json")
                .content("{\"olderThanDays\":5,\"confirm\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.matchedEvents").value(0))
        .andExpect(jsonPath("$.data.deleted").value(true));
    assertEquals(1, jobs.events(alice, s(job, "id"), 0).size());

    mvc.perform(
            post("/maintenance/events:cleanup")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"olderThanDays\":5}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.matchedEvents").value(1))
        .andExpect(jsonPath("$.data.deleted").value(false));
    assertEquals(1, jobs.events(alice, s(job, "id"), 0).size());

    mvc.perform(
            post("/maintenance/events:cleanup")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"olderThanDays\":5,\"confirm\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.deleted").value(true));
    assertTrue(jobs.events(alice, s(job, "id"), 0).isEmpty());

    mvc.perform(
            post("/maintenance/events:cleanup")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"olderThanDays\":0}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/maintenance/events:cleanup")
                .contentType("application/json")
                .content("{\"olderThanDays\":5}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void apiCrudSseFailureAndCrossUser() throws Exception {
    var created =
        mvc.perform(
                post("/chat/sessions")
                    .header("Authorization", "Bearer " + token)
                    .contentType("application/json")
                    .content("{}"))
            .andExpect(status().isCreated())
            .andReturn();
    String session = s(map(decode(created.getResponse().getContentAsString()).get("data")), "id");
    mvc.perform(get("/chat/sessions/" + session).header("Authorization", "Bearer " + btoken))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/chat/sessions/" + session + "/messages:stream")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"content\":\"测试\"}"))
        .andExpect(content().contentTypeCompatibleWith("text/event-stream"))
        .andExpect(content().string(org.hamcrest.Matchers.containsString(": connected")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("event: error")));
    mvc.perform(get("/unknown").header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound());
  }

  @Test
  void sseCommentFramesKeepStreamsAliveWithoutBusinessEvents() throws Exception {
    var res = new org.springframework.mock.web.MockHttpServletResponse();
    Protocol.stream(res);
    Protocol.comment(res, "ping");
    assertEquals("text/event-stream;charset=UTF-8", res.getContentType());
    assertEquals(": connected\n\n: ping\n\n", res.getContentAsString());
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
  void embeddingsBatchingAndDimensionValidation() throws Exception {
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    AtomicInteger calls = new AtomicInteger();
    server.createContext(
        "/v1/embeddings",
        exchange -> {
          var request =
              decode(
                  new String(
                      exchange.getRequestBody().readAllBytes(),
                      java.nio.charset.StandardCharsets.UTF_8));
          List<?> inputs = (List<?>) request.get("input");
          assertTrue(inputs.size() <= 10);
          assertTrue(inputs.stream().allMatch(x -> x instanceof String));
          assertEquals(1024, n(request.get("dimensions")));
          calls.incrementAndGet();
          var rows = new ArrayList<Map<String, Object>>();
          for (int i = 0; i < inputs.size(); i++)
            rows.add(obj("index", i, "embedding", Collections.nCopies(1024, 0.2)));
          byte[] body = encode(obj("data", rows)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    try {
      config
          .section("llm")
          .put("baseUrl", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
      config.section("llm").put("apiKey", "test-key");
      var provider = new QwenProvider(config);
      assertEquals(23, provider.embeddings(Collections.nCopies(23, "真实字符串输入")).size());
      assertEquals(3, calls.get());
    } finally {
      server.stop(0);
    }
  }

  @Test
  void retrievalRanksAndScopedCandidates() {
    String kb = "kb_" + alice;
    var uploaded =
        knowledge.upload(
            alice,
            kb,
            "rank.md",
            "text/markdown",
            "Java 检索证据".getBytes(java.nio.charset.StandardCharsets.UTF_8),
            obj("strategy", "paragraph"),
            false,
            obj());
    String doc = s(map(uploaded.get("document")), "id");
    var d = knowledge.get(alice, kb, doc);
    d.put("indexStatus", "indexed");
    store.put("document", alice, kb, d);
    store.db.update(
        "INSERT INTO knowledge_chunks VALUES(?,?,?,?,?,?,?)",
        "chunk-owned",
        alice,
        kb,
        doc,
        "Java 检索证据",
        "rank.md",
        "{}");
    store.db.update(
        "INSERT INTO knowledge_chunks VALUES(?,?,?,?,?,?,?)",
        "chunk-foreign",
        bob,
        "kb_" + bob,
        "foreign-doc",
        "Java 私有信息",
        "private.md",
        "{}");
    doReturn(List.of(Collections.nCopies(1024, 0.1f))).when(model).embeddings(anyList());
    when(vector.search(eq(alice), eq(kb), anyList()))
        .thenReturn(List.of(obj("id", "chunk-owned", "score", 0.8)));
    doReturn(List.of(obj("index", 0, "relevance_score", 0.95)))
        .when(model)
        .rerank(anyString(), anyList());
    var refs = knowledge.retrieve(alice, "Java");
    assertEquals(1, refs.size());
    for (String key :
        List.of(
            "vectorRank",
            "bm25Rank",
            "rerankRank",
            "vectorScore",
            "bm25Score",
            "rrfScore",
            "rerankScore")) assertNotNull(refs.get(0).get(key));
    assertEquals(doc, refs.get(0).get("documentId"));
    assertFalse(s(refs.get(0), "content").isBlank());
    verify(model).rerank(eq("Java"), argThat(v -> v.size() == 1 && !v.get(0).contains("私有")));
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

  interface Check {
    boolean ready();
  }

  private void await(Check check) throws Exception {
    long end = System.nanoTime() + 15_000_000_000L;
    while (!check.ready() && System.nanoTime() < end) Thread.sleep(100);
    assertTrue(check.ready());
  }

  @Test
  void exhaustedLeasePublishesTerminalStateAndEvent() throws Exception {
    AtomicInteger terminal = new AtomicInteger();
    jobs.listeners.add(
        j -> {
          if (s(j, "status").equals("failed")) terminal.incrementAndGet();
        });
    var job = jobs.enqueue(alice, "unregistered", "expired", obj(), null);
    store.db.update(
        "UPDATE background_jobs SET"
            + " status='running',attempt=max_attempts,lease_owner='dead',lease_expires_at=? WHERE"
            + " id=?",
        Instant.now().minusSeconds(1).toString(),
        job.get("id"));
    await(() -> s(jobs.get(alice, s(job, "id")), "status").equals("failed") && terminal.get() == 1);
    assertNotNull(jobs.get(alice, s(job, "id")).get("completedAt"));
    assertEquals("error", s(jobs.events(alice, s(job, "id"), 0).get(0), "type"));
  }

  @Test
  void retrievalFiltersTokensAndOwnerConflict() {
    assertTrue(
        KnowledgeService.tokens("数据库 JavaTrace42")
            .containsAll(List.of("数", "据", "库", "数据", "据库", "javatrace42")));
    assertThrows(ApiException.class, () -> knowledge.retrieve(alice, obj("query", " ")));
    assertThrows(
        ApiException.class, () -> knowledge.retrieve(alice, obj("query", "Java", "topK", 6)));
    assertThrows(
        ApiException.class,
        () ->
            knowledge.retrieve(
                alice,
                obj("query", "Java", "filters", obj("knowledgeBaseIds", List.of("kb_" + bob)))));
    assertThrows(
        ApiException.class,
        () ->
            knowledge.retrieve(
                alice, obj("query", "Java", "filters", obj("documentIds", List.of("foreign")))));
    store.put("prompt", alice, "", obj("id", "same", "content", "Alice"));
    assertThrows(
        ApiException.class,
        () -> store.put("prompt", bob, "", obj("id", "same", "content", "Bob")));
    assertEquals("Alice", s(store.get("prompt", alice, "same"), "content"));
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
  void mcpToolSpecificTimeoutDoesNotChangeConnectionAndQueryErrorsAreNotBlindlyRetried() {
    config.data.put("mcp", obj("toolTimeoutSeconds", obj("TextToSearchLogQuery", 60)));
    var service = spy(new McpService(store, config));
    var client = mock(io.agentscope.core.tool.mcp.McpClientWrapper.class);
    doReturn(client).when(service).connect(anyMap());
    var connection = obj("name", "CLS", "timeoutSeconds", 15, "retries", 2);
    var textTool = obj("name", "TextToSearchLogQuery", "connection", connection);
    when(client.callTool(anyString(), anyMap())).thenReturn(reactor.core.publisher.Mono.just(
        new io.modelcontextprotocol.spec.McpSchema.CallToolResult("generated CQL", false)));
    service.call(textTool, obj());
    verify(service).connect(argThat(c -> n(c.get("timeoutSeconds")) == 60));
    assertEquals(15, n(connection.get("timeoutSeconds")));
    assertEquals(15, service.toolTimeoutSeconds(connection, "SearchLog"));
    assertEquals(120, service.toolTimeoutSeconds(obj("timeoutSeconds", 120), "TextToSearchLogQuery"));
    clearInvocations(service, client);
    when(client.callTool(anyString(), anyMap())).thenReturn(reactor.core.publisher.Mono.just(
        new io.modelcontextprotocol.spec.McpSchema.CallToolResult(encode(obj("message", "QueryError: invalid date_format", "stack", "INTERNAL_STACK_MARKER")), true)));
    var error = assertThrows(McpService.ToolFailure.class,
        () -> service.call(obj("name", "SearchLog", "connection", connection), obj()));
    assertFalse(error.retryable);
    assertTrue(error.getMessage().contains("invalid date_format"));
    assertFalse(error.getMessage().contains("INTERNAL_STACK_MARKER"));
    verify(client, times(1)).callTool(anyString(), anyMap());
    verify(client).close();
  }

  @Test
  void mcpTimeoutMessageShowsEffectiveTimeoutAndRetainsTransientRetry() {
    config.data.put("mcp", obj("toolTimeoutSeconds", obj("TextToSearchLogQuery", 60)));
    var service = spy(new McpService(store, config));
    var client = mock(io.agentscope.core.tool.mcp.McpClientWrapper.class);
    doReturn(client).when(service).connect(anyMap());
    when(client.callTool(anyString(), anyMap())).thenReturn(reactor.core.publisher.Mono.error(
        new RuntimeException(new java.util.concurrent.TimeoutException("verbose reactor timeout"))));
    var error = assertThrows(McpService.ToolFailure.class,
        () -> service.call(obj("name", "TextToSearchLogQuery", "connection", obj("timeoutSeconds", 15, "retries", 1)), obj()));
    assertTrue(error.retryable);
    assertTrue(error.getMessage().contains("60 秒"));
    verify(client, times(2)).callTool(anyString(), anyMap());
    verify(client, times(2)).close();
  }

  @Test
  void mcpDiscoveryRetriesConfiguredTransientFailureAndClosesClients() {
    var service = spy(new McpService(store, config));
    var client = mock(io.agentscope.core.tool.mcp.McpClientWrapper.class);
    doReturn(client).when(service).connect(anyMap());
    doReturn(
            reactor.core.publisher.Mono.error(new IllegalStateException("暂时失败")),
            reactor.core.publisher.Mono.just(List.of()))
        .when(client)
        .listTools();
    assertTrue(service.discover(obj("name", "health", "retries", 1)).isEmpty());
    verify(service, times(2)).connect(anyMap());
    verify(client, times(2)).close();
  }

  @Test
  void expiredSessionIsRejectedAndLastSeenWritesAreThrottled() {
    String hash = AuthService.digest(token);
    store.db.update(
        "UPDATE auth_sessions SET expires_at=? WHERE token_hash=?",
        Instant.now().minusSeconds(1).toString(),
        hash);
    var expired = assertThrows(ApiException.class, () -> auth.current(token));
    assertEquals("AUTH_UNAUTHENTICATED", expired.code);

    String fresh =
        s(auth.login(obj("email", "alice@example.test", "password", "TestPass123!")), "accessToken");
    String freshHash = AuthService.digest(fresh);
    assertNotNull(
        store.db.queryForObject(
            "SELECT expires_at FROM auth_sessions WHERE token_hash=?", String.class, freshHash));
    store.db.update(
        "UPDATE auth_sessions SET last_seen_at=? WHERE token_hash=?",
        Instant.now().minusSeconds(120).toString(),
        freshHash);
    String before =
        store.db.queryForObject(
            "SELECT last_seen_at FROM auth_sessions WHERE token_hash=?", String.class, freshHash);
    assertEquals(alice, s(auth.current(fresh), "id"));
    String after =
        store.db.queryForObject(
            "SELECT last_seen_at FROM auth_sessions WHERE token_hash=?", String.class, freshHash);
    assertNotEquals(before, after);
    auth.current(fresh);
    assertEquals(
        after,
        store.db.queryForObject(
            "SELECT last_seen_at FROM auth_sessions WHERE token_hash=?", String.class, freshHash));

    store.db.update("UPDATE auth_sessions SET expires_at=NULL WHERE token_hash=?", freshHash);
    auth.current(fresh);
    assertNotNull(
        store.db.queryForObject(
            "SELECT expires_at FROM auth_sessions WHERE token_hash=?", String.class, freshHash));
  }

  @Test
  void mcpCatalogIsCachedAndInvalidated() {
    var service = spy(new McpService(store, config));
    var client = mock(io.agentscope.core.tool.mcp.McpClientWrapper.class);
    doReturn(client).when(service).connect(anyMap());
    when(client.listTools()).thenReturn(reactor.core.publisher.Mono.just(List.of()));
    store.put(
        "mcp",
        alice,
        "",
        obj(
            "id", "mcp_cached",
            "name", "CLS",
            "url", "http://127.0.0.1:3000/sse",
            "transport", "sse",
            "enabled", true,
            "timeoutSeconds", 15,
            "retries", 0));
    assertTrue(service.tools(alice).isEmpty());
    assertTrue(service.tools(alice).isEmpty());
    verify(service, times(1)).connect(anyMap());
    service.invalidate(alice, "mcp_cached");
    service.tools(alice);
    verify(service, times(2)).connect(anyMap());
  }

  @Test
  void readyDependencyChecksAreCachedWhileConfigCheckStaysFresh() throws Exception {
    config.data.put(
        "backend",
        obj(
            "port", 8081,
            "memoryDatabaseUrl", "jdbc:sqlite:./test.db",
            "readyCacheSeconds", 30));
    config.data.put(
        "llm",
        obj(
            "apiKey", "test",
            "baseUrl", "http://127.0.0.1:1",
            "chatModel", "test",
            "embeddingModel", "test",
            "rerankModel", "test",
            "rerankUrl", "http://127.0.0.1:1",
            "embeddingDimensions", 1024,
            "modelCapabilities", obj("test", obj("contextWindowTokens", 10000))));
    config.data.put("vectorStore", obj("uri", "http://127.0.0.1:1", "vectorDimension", 1024));
    config.data.put("mcp", obj("clsSseUrl", "http://127.0.0.1:1/sse"));
    mvc.perform(get("/ready")).andExpect(status().isOk());
    mvc.perform(get("/ready")).andExpect(status().isOk());
    verify(model, times(1)).answer("仅回复OK", "健康检查");
    mvc.perform(get("/config/check")).andExpect(status().isOk());
    verify(model, times(2)).answer("仅回复OK", "健康检查");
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
  void retrievalSkipsDeletedDocumentsAndReportsThem() {
    String kb = "kb_" + alice;
    var uploaded =
        knowledge.upload(
            alice,
            kb,
            "deleted.md",
            "text/markdown",
            "Java 已删除证据".getBytes(java.nio.charset.StandardCharsets.UTF_8),
            obj("strategy", "paragraph"),
            false,
            obj());
    String doc = s(map(uploaded.get("document")), "id");
    var indexed = knowledge.get(alice, kb, doc);
    indexed.put("indexStatus", "indexed");
    store.put("document", alice, kb, indexed);
    store.db.update(
        "INSERT INTO knowledge_chunks VALUES(?,?,?,?,?,?,?)",
        "chunk-deleted",
        alice,
        kb,
        doc,
        "Java 已删除证据",
        "deleted.md",
        "{}");
    indexed.put("status", "deleted");
    store.put("document", alice, kb, indexed);
    doReturn(List.of(Collections.nCopies(1024, 0.1f))).when(model).embeddings(anyList());
    when(vector.search(eq(alice), eq(kb), anyList()))
        .thenReturn(List.of(obj("id", "chunk-deleted", "score", 0.8)));
    var result = knowledge.retrieveWithSkipped(alice, obj("query", "Java"));
    assertTrue(result.references().isEmpty());
    assertEquals(List.of(doc), result.skippedDocumentIds());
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
