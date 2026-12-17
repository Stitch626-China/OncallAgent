package io.agentjava.store;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;

import io.agentjava.config.ProjectConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/** 迁移脚本切分与 V5 词法索引迁移：触发器 BEGIN ... END 保持完整，迁移幂等。 */
class StoreMigrationTest {
  @TempDir Path root;

  @Test
  void triggerBodyStaysTogether() {
    var statements =
        Store.statements(
            "CREATE VIRTUAL TABLE t USING fts5(c);\n"
                + "CREATE TRIGGER x AFTER INSERT ON k BEGIN\n"
                + "  INSERT INTO t(rowid) VALUES (new.rowid);\n"
                + "END;\n"
                + "CREATE TRIGGER y AFTER DELETE ON k BEGIN\n"
                + "  INSERT INTO t(t, rowid, c) VALUES('delete', old.rowid, old.c);\n"
                + "END;");
    assertEquals(3, statements.size());
    assertTrue(statements.get(1).trim().startsWith("CREATE TRIGGER x"));
    assertTrue(statements.get(1).trim().endsWith("END;"));
    assertTrue(statements.get(2).trim().endsWith("END;"));
  }

  @Test
  void plainStatementsSplitBySemicolon() {
    assertEquals(2, Store.statements("CREATE TABLE a(x);CREATE INDEX i ON a(x)").size());
  }

  @Test
  void trailingAndBlankFragmentsSkipped() {
    assertEquals(1, Store.statements("CREATE TABLE a(x);\n").size());
    assertEquals(2, Store.statements("CREATE TABLE a(x);;\nCREATE TABLE b(y);\n").size());
  }

  @Test
  void v5ScriptSplitsIntoFourStatementsWithBothTriggersIntact() throws Exception {
    var statements = Store.statements(resource("db/migration/V5.sql"));
    assertEquals(4, statements.size());
    assertTrue(statements.get(1).contains("AFTER INSERT"));
    assertTrue(statements.get(1).trim().endsWith("END;"));
    assertTrue(statements.get(2).contains("AFTER DELETE"));
    assertTrue(statements.get(2).trim().endsWith("END;"));
    assertTrue(statements.get(3).contains("'rebuild'"));
  }

  @Test
  void v5MigrationRebuildsLegacyChunksSyncsTriggersAndIsIdempotent() throws Exception {
    var config = config();
    var ds = new SQLiteDataSource();
    ds.setUrl("jdbc:sqlite:" + config.database());
    try (var conn = ds.getConnection();
        var st = conn.createStatement()) {
      st.execute(
          "CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL)");
      for (int version = 1; version <= 4; version++) {
        for (String statement : Store.statements(resource("db/migration/V" + version + ".sql")))
          st.execute(statement);
        st.execute(
            "INSERT INTO schema_migrations VALUES(" + version + ", '2026-12-15T00:00:00Z')");
      }
      st.execute(
          "INSERT INTO users VALUES('u1','u1@example.test','U1','hash','2026-12-15T00:00:00Z')");
      st.execute(
          "INSERT INTO knowledge_chunks VALUES('chunk-legacy','u1','kb_u1','doc-legacy',"
              + "'磁盘空间不足导致告警','legacy.md','{}')");
    }

    var store = new Store(config);
    assertEquals(
        List.of(1, 2, 3, 4, 5),
        store.db.queryForList(
            "SELECT version FROM schema_migrations ORDER BY version", Integer.class));
    String appliedAt =
        store.db.queryForObject(
            "SELECT applied_at FROM schema_migrations WHERE version=5", String.class);
    assertEquals(List.of("chunk-legacy"), ftsIds(store, "磁盘空间不足", "u1", "kb_u1"));
    store.db.execute(
        "INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('integrity-check')");

    store.db.update(
        "INSERT INTO knowledge_chunks VALUES('chunk-new','u1','kb_u1','doc-new',"
            + "'连接池耗尽导致超时','new.md','{}')");
    assertEquals(List.of("chunk-new"), ftsIds(store, "连接池耗尽", "u1", "kb_u1"));
    store.db.update("DELETE FROM knowledge_chunks WHERE id='chunk-new'");
    assertTrue(ftsIds(store, "连接池耗尽", "u1", "kb_u1").isEmpty());
    assertEquals(
        1, store.db.queryForObject("SELECT count(*) FROM knowledge_chunks", Integer.class));
    store.db.execute(
        "INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('integrity-check')");

    // 重复启动不会再执行 V5（否则建表/主键冲突），版本与时间保持不变
    var restarted = new Store(config);
    assertEquals(
        appliedAt,
        restarted.db.queryForObject(
            "SELECT applied_at FROM schema_migrations WHERE version=5", String.class));
    assertEquals(
        5, restarted.db.queryForObject("SELECT count(*) FROM schema_migrations", Integer.class));
    assertEquals(List.of("chunk-legacy"), ftsIds(restarted, "磁盘空间不足", "u1", "kb_u1"));
    restarted.db.execute(
        "INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('integrity-check')");
  }

  private ProjectConfig config() throws Exception {
    Files.createDirectories(root.resolve("config"));
    Files.writeString(
        root.resolve("config/project.json"),
        encode(obj("backend", obj("memoryDatabaseUrl", "jdbc:sqlite:./test.db"))));
    Files.writeString(root.resolve("config/user.project.json"), "{}");
    return new ProjectConfig(root);
  }

  private String resource(String path) throws Exception {
    try (var stream = getClass().getClassLoader().getResourceAsStream(path)) {
      assertNotNull(stream, path);
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static List<String> ftsIds(Store store, String phrase, String owner, String kb) {
    return store.db.queryForList(
        "SELECT c.id FROM knowledge_chunks_fts"
            + " JOIN knowledge_chunks c ON c.rowid = knowledge_chunks_fts.rowid"
            + " WHERE knowledge_chunks_fts MATCH ? AND c.owner=? AND c.kb=?"
            + " ORDER BY bm25(knowledge_chunks_fts), c.id",
        String.class,
        "\"" + phrase + "\"",
        owner,
        kb);
  }
}
