package io.agentjava.knowledge;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.agentjava.config.ProjectConfig;
import io.agentjava.jobs.JobRuntime;
import io.agentjava.model.QwenProvider;
import io.agentjava.store.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** P30 FTS5 trigram 词法索引：同步、隔离、中文子串、短查询回退与过滤契约。 */
class KnowledgeLexicalTest {
  private static final String ALICE = "user_alice";
  private static final String BOB = "user_bob";
  private static final String AKB = "kb_" + ALICE;
  private static final String BKB = "kb_" + BOB;

  @TempDir Path root;
  Store store;
  QwenProvider model;
  VectorStore vector;
  JobRuntime jobs;
  KnowledgeService knowledge;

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
    var config = new ProjectConfig(root);
    store = new Store(config);
    insertUser(ALICE);
    insertUser(BOB);
    jobs = new JobRuntime(store);
    model =
        mock(
            QwenProvider.class,
            withSettings().useConstructor(config).defaultAnswer(CALLS_REAL_METHODS));
    doReturn(mock(io.agentscope.extensions.model.openai.OpenAIChatModel.class)).when(model).model();
    doReturn(List.of(Collections.nCopies(1024, 0.1f))).when(model).embeddings(anyList());
    doAnswer(
            inv -> {
              List<?> texts = inv.getArgument(1);
              List<Map<String, Object>> ranks = new ArrayList<>();
              for (int i = 0; i < texts.size(); i++)
                ranks.add(obj("index", i, "relevance_score", 0.9 - i * 0.01));
              return ranks;
            })
        .when(model)
        .rerank(anyString(), anyList());
    vector = mock(VectorStore.class);
    when(vector.search(anyString(), anyString(), anyList())).thenReturn(List.of());
    when(vector.search(anyString(), anyString(), anyList(), anyList())).thenReturn(List.of());
    knowledge = new KnowledgeService(store, vector, model, jobs);
  }

  @AfterEach
  void cleanup() {
    if (jobs != null) jobs.stop();
  }

  @Test
  void lexicalIndexSyncsWithWriteDeleteAndRebuild() {
    document(ALICE, AKB, "doc-rebuild", obj());
    chunk("chunk-old", ALICE, AKB, "doc-rebuild", "旧版磁盘空间不足告警", obj());
    assertEquals(List.of("chunk-old"), ids(refs(ALICE, obj("query", "磁盘空间不足"))));

    store.db.update(
        "DELETE FROM knowledge_chunks WHERE owner=? AND document_id=?", ALICE, "doc-rebuild");
    chunk("chunk-new", ALICE, AKB, "doc-rebuild", "新版连接池耗尽告警", obj());
    assertTrue(refs(ALICE, obj("query", "磁盘空间不足")).isEmpty());
    assertEquals(List.of("chunk-new"), ids(refs(ALICE, obj("query", "连接池耗尽"))));
    store.db.execute(
        "INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('integrity-check')");

    document(ALICE, AKB, "doc-delete", obj());
    chunk("chunk-delete", ALICE, AKB, "doc-delete", "待删除磁盘空间不足证据", obj());
    assertEquals(List.of("chunk-delete"), ids(refs(ALICE, obj("query", "磁盘空间不足"))));
    knowledge.delete(ALICE, AKB, "doc-delete");
    assertTrue(refs(ALICE, obj("query", "磁盘空间不足")).isEmpty());
    assertTrue(
        store.db
            .queryForList("SELECT id FROM knowledge_chunks WHERE document_id='doc-delete'")
            .isEmpty());
    store.db.execute(
        "INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('integrity-check')");
  }

  @Test
  void lexicalIsolationByOwnerAndKnowledgeBase() {
    document(ALICE, AKB, "doc-a", obj());
    chunk("chunk-a", ALICE, AKB, "doc-a", "磁盘空间不足告警", obj());
    document(BOB, BKB, "doc-b", obj());
    chunk("chunk-b", BOB, BKB, "doc-b", "磁盘空间不足告警", obj());
    document(ALICE, "kb_other", "doc-other", obj());
    chunk("chunk-other", ALICE, "kb_other", "doc-other", "磁盘空间不足告警", obj());

    assertEquals(List.of("chunk-a"), ids(refs(ALICE, obj("query", "磁盘空间不足"))));
    assertEquals(List.of("chunk-b"), ids(refs(BOB, obj("query", "磁盘空间不足"))));
  }

  @Test
  void chineseSubstringAndShortQueryFallback() {
    document(ALICE, AKB, "doc-grid", obj());
    chunk("chunk-grid", ALICE, AKB, "doc-grid", "磁盘空间不足导致服务不可用", obj());
    document(ALICE, AKB, "doc-net", obj());
    chunk("chunk-net", ALICE, AKB, "doc-net", "网络延迟升高", obj());

    var longRefs = refs(ALICE, obj("query", "磁盘空间不足", "topK", 5));
    assertEquals(List.of("chunk-grid"), ids(longRefs));
    assertNotNull(longRefs.get(0).get("bm25Rank"));
    assertNotNull(longRefs.get(0).get("bm25Score"));
    assertTrue(((Number) longRefs.get(0).get("bm25Score")).doubleValue() > 0);

    assertTrue(KnowledgeService.matchExpression("磁盘").isBlank());
    var shortRefs = refs(ALICE, obj("query", "磁盘", "topK", 5));
    assertEquals(List.of("chunk-grid"), ids(shortRefs));
    assertNotNull(shortRefs.get(0).get("bm25Rank"));

    document(ALICE, AKB, "doc-log", obj());
    chunk("chunk-log", ALICE, AKB, "doc-log", "日志采集异常", obj());
    assertEquals(List.of("chunk-log"), ids(refs(ALICE, obj("query", "日志"))));
  }

  @Test
  void matchExpressionNormalizesMixedPhrasesAndFallback() {
    assertEquals(
        "\"ERROR\" \"连接池耗尽\"", KnowledgeService.matchExpression("日志, ERROR: 连接池耗尽！"));
    assertEquals(
        "\"ConnectionPool_Timeout\" \"连接池耗尽\"",
        KnowledgeService.matchExpression("ConnectionPool_Timeout 连接池耗尽"));
    assertEquals("", KnowledgeService.matchExpression("ab cd"));
    assertEquals("", KnowledgeService.matchExpression("磁盘 空间 不足"));
    assertEquals("", KnowledgeService.matchExpression("缓存, 击穿"));
    assertEquals("\"v2_0\"", KnowledgeService.matchExpression("v2_0"));

    document(ALICE, AKB, "doc-mixed", obj());
    chunk("chunk-mixed", ALICE, AKB, "doc-mixed", "ERROR 连接池耗尽 异常样本", obj());
    document(ALICE, AKB, "doc-only-cn", obj());
    chunk("chunk-only-cn", ALICE, AKB, "doc-only-cn", "连接池耗尽但无错误码", obj());
    var mixed = refs(ALICE, obj("query", "日志, ERROR: 连接池耗尽！", "topK", 5));
    assertEquals(List.of("chunk-mixed"), ids(mixed));
    assertNotNull(mixed.get(0).get("bm25Rank"));
    assertNotNull(mixed.get(0).get("bm25Score"));

    document(ALICE, AKB, "doc-cache", obj());
    chunk("chunk-cache", ALICE, AKB, "doc-cache", "缓存击穿排查", obj());
    assertEquals(
        List.of("chunk-cache"), ids(refs(ALICE, obj("query", "缓存, 击穿", "topK", 5))));
  }

  @Test
  void filtersTopKAndRrfContractStayStable() {
    document(ALICE, AKB, "doc-a", obj("knowledgeType", "runbook"));
    chunk("chunk-a", ALICE, AKB, "doc-a", "磁盘空间不足处理手册", obj("knowledgeType", "runbook"));
    document(ALICE, AKB, "doc-b", obj("knowledgeType", "faq"));
    chunk("chunk-b", ALICE, AKB, "doc-b", "磁盘空间不足常见问题", obj("knowledgeType", "faq"));
    when(vector.search(eq(ALICE), eq(AKB), anyList()))
        .thenReturn(List.of(obj("id", "chunk-a", "score", 0.8)));

    var both = refs(ALICE, obj("query", "磁盘空间不足", "topK", 5));
    assertEquals(Set.of("chunk-a", "chunk-b"), new HashSet<>(ids(both)));
    var hitA = both.stream().filter(x -> s(x, "id").equals("chunk-a")).findFirst().orElseThrow();
    for (String key :
        List.of(
            "vectorRank",
            "vectorScore",
            "bm25Rank",
            "bm25Score",
            "rerankRank",
            "rerankScore",
            "rrfScore")) assertNotNull(hitA.get(key));
    assertEquals(1, n(hitA.get("vectorRank")));
    int bmRank = n(hitA.get("bm25Rank"));
    assertEquals(
        1.0 / 61 + 1.0 / (60 + bmRank), ((Number) hitA.get("rrfScore")).doubleValue(), 1e-9);

    var byDoc =
        refs(
            ALICE,
            obj(
                "query",
                "磁盘空间不足",
                "topK",
                5,
                "filters",
                obj("documentIds", List.of("doc-b"))));
    assertEquals(List.of("chunk-b"), ids(byDoc));
    assertNull(byDoc.get(0).get("vectorRank"));

    var byMeta =
        refs(
            ALICE,
            obj(
                "query",
                "磁盘空间不足",
                "topK",
                5,
                "filters",
                obj("metadata", obj("knowledgeType", "faq"))));
    assertEquals(List.of("chunk-b"), ids(byMeta));
    assertNull(byMeta.get(0).get("vectorRank"));
    assertEquals(1, n(byMeta.get(0).get("bm25Rank")));
    assertEquals(1.0 / 61, ((Number) byMeta.get(0).get("rrfScore")).doubleValue(), 1e-9);

    var topOne = refs(ALICE, obj("query", "磁盘空间不足", "topK", 1));
    assertEquals(1, topOne.size());
    assertEquals(1, n(topOne.get(0).get("rerankRank")));

    document(ALICE, AKB, "doc-target", obj("group", "target"));
    chunk("chunk-target", ALICE, AKB, "doc-target", "磁盘空间不足定位", obj("group", "target"));
    document(ALICE, AKB, "doc-noisy", obj("group", "other"));
    String noisy = "磁盘空间不足 ".repeat(30);
    for (int i = 0; i < 21; i++)
      chunk("chunk-noisy-" + i, ALICE, AKB, "doc-noisy", noisy, obj("group", "other"));
    var byGroup =
        refs(
            ALICE,
            obj(
                "query",
                "磁盘空间不足",
                "topK",
                5,
                "filters",
                obj("metadata", obj("group", "target"))));
    assertEquals(List.of("chunk-target"), ids(byGroup));
  }

  @Test
  void metadataFilterFindsMatchesBeyondLegacyLimit() {
    document(ALICE, AKB, "doc-target", obj("group", "target", "severity", 3, "active", true));
    chunk(
        "chunk-target",
        ALICE,
        AKB,
        "doc-target",
        "磁盘空间不足定位",
        obj("group", "target", "severity", 3, "active", true));
    document(ALICE, AKB, "doc-noisy", obj("group", "other", "severity", 1, "active", false));
    String noisy = "磁盘空间不足 ".repeat(30);
    for (int i = 0; i < 60; i++)
      chunk(
          "chunk-noisy-" + i,
          ALICE,
          AKB,
          "doc-noisy",
          noisy,
          obj("group", "other", "severity", 1, "active", false));

    var filtered =
        refs(
            ALICE,
            obj(
                "query",
                "磁盘空间不足",
                "topK",
                5,
                "filters",
                obj(
                    "metadata",
                    obj("group", "target", "severity", 3, "active", true))));
    assertEquals(List.of("chunk-target"), ids(filtered));
    assertEquals(1, n(filtered.get(0).get("bm25Rank")));
    assertEquals(1.0 / 61, ((Number) filtered.get(0).get("rrfScore")).doubleValue(), 1e-9);
  }

  @Test
  void vectorRankIsContinuousAfterFiltering() {
    document(ALICE, AKB, "doc-keep", obj("group", "target"));
    chunk("chunk-keep-1", ALICE, AKB, "doc-keep", "向量命中一", obj("group", "target"));
    chunk("chunk-keep-2", ALICE, AKB, "doc-keep", "向量命中二", obj("group", "target"));
    document(ALICE, AKB, "doc-meta", obj("group", "other"));
    chunk("chunk-meta", ALICE, AKB, "doc-meta", "向量命中其他", obj("group", "other"));
    document(ALICE, AKB, "doc-other", obj("group", "target"));
    chunk("chunk-other-doc", ALICE, AKB, "doc-other", "向量命中别文档", obj("group", "target"));
    when(vector.search(eq(ALICE), eq(AKB), anyList()))
        .thenReturn(
            List.of(
                obj("id", "chunk-meta", "score", 0.9),
                obj("id", "chunk-keep-1", "score", 0.8),
                obj("id", "chunk-missing", "score", 0.7),
                obj("id", "chunk-keep-2", "score", 0.6)));

    var byMeta =
        refs(
            ALICE,
            obj(
                "query",
                "unmatchedterm",
                "topK",
                5,
                "filters",
                obj("metadata", obj("group", "target"))));
    assertEquals(List.of("chunk-keep-1", "chunk-keep-2"), ids(byMeta));
    assertEquals(1, n(byMeta.get(0).get("vectorRank")));
    assertEquals(2, n(byMeta.get(1).get("vectorRank")));
    assertEquals(1.0 / 61, ((Number) byMeta.get(0).get("rrfScore")).doubleValue(), 1e-9);
    assertEquals(1.0 / 62, ((Number) byMeta.get(1).get("rrfScore")).doubleValue(), 1e-9);
    assertNull(byMeta.get(0).get("bm25Rank"));
    assertNull(byMeta.get(1).get("bm25Rank"));

    when(vector.search(eq(ALICE), eq(AKB), anyList(), anyList()))
        .thenReturn(
            List.of(
                obj("id", "chunk-other-doc", "score", 0.9),
                obj("id", "chunk-keep-1", "score", 0.8),
                obj("id", "chunk-keep-2", "score", 0.7)));
    var byDoc =
        refs(
            ALICE,
            obj(
                "query",
                "unmatchedterm",
                "topK",
                5,
                "filters",
                obj("documentIds", List.of("doc-keep"))));
    assertEquals(List.of("chunk-keep-1", "chunk-keep-2"), ids(byDoc));
    assertEquals(1, n(byDoc.get(0).get("vectorRank")));
    assertEquals(2, n(byDoc.get(1).get("vectorRank")));
    assertEquals(1.0 / 61, ((Number) byDoc.get(0).get("rrfScore")).doubleValue(), 1e-9);
    assertEquals(1.0 / 62, ((Number) byDoc.get(1).get("rrfScore")).doubleValue(), 1e-9);
  }

  @Test
  void equalScoresRankByIdDeterministically() {
    document(ALICE, AKB, "doc-tie", obj());
    chunk("chunk-tie-b", ALICE, AKB, "doc-tie", "磁盘空间不足导致告警", obj());
    chunk("chunk-tie-a", ALICE, AKB, "doc-tie", "磁盘空间不足导致告警", obj());
    var refs = refs(ALICE, obj("query", "磁盘空间不足"));
    assertEquals(List.of("chunk-tie-a", "chunk-tie-b"), ids(refs));
    assertEquals(1, n(refs.get(0).get("bm25Rank")));
    assertEquals(2, n(refs.get(1).get("bm25Rank")));
  }

  private void insertUser(String id) {
    store.db.update(
        "INSERT INTO users(id,email,display_name,password_hash,created_at) VALUES(?,?,?,?,?)",
        id,
        id + "@example.test",
        id,
        "hash",
        now());
  }

  private void document(String owner, String kb, String docId, Map<String, Object> metadata) {
    store.put(
        "document",
        owner,
        kb,
        obj(
            "id",
            docId,
            "knowledgeBaseId",
            kb,
            "filename",
            docId + ".md",
            "status",
            "ready",
            "indexStatus",
            "indexed",
            "metadata",
            metadata,
            "uploadedAt",
            now(),
            "updatedAt",
            now()));
  }

  private void chunk(
      String id,
      String owner,
      String kb,
      String docId,
      String content,
      Map<String, Object> metadata) {
    store.db.update(
        "INSERT INTO knowledge_chunks VALUES(?,?,?,?,?,?,?)",
        id,
        owner,
        kb,
        docId,
        content,
        docId + ".md",
        encode(metadata));
  }

  private List<Map<String, Object>> refs(String owner, Map<String, Object> input) {
    return knowledge.retrieveWithSkipped(owner, input).references();
  }

  private static List<String> ids(List<Map<String, Object>> refs) {
    return refs.stream().map(x -> s(x, "id")).toList();
  }
}
