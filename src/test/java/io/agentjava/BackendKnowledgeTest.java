package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.api.ApiException;
import io.agentjava.knowledge.DocumentSplitter;
import io.agentjava.knowledge.KnowledgeService;
import io.agentjava.knowledge.VectorStore;
import io.agentjava.model.QwenProvider;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BackendKnowledgeTest extends BackendTestSupport {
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
                alice, obj("query", "Java", "filters", obj("documentIds", List.of("foreign")))));
    store.put("prompt", alice, "", obj("id", "same", "content", "Alice"));
    assertThrows(
        ApiException.class,
        () -> store.put("prompt", bob, "", obj("id", "same", "content", "Bob")));
    assertEquals("Alice", s(store.get("prompt", alice, "same"), "content"));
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
}
