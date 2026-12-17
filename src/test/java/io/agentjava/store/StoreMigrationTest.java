package io.agentjava.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 迁移脚本切分：普通语句按分号拆分，触发器 BEGIN ... END 保持完整。 */
class StoreMigrationTest {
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
}
