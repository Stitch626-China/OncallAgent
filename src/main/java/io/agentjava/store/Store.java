package io.agentjava.store;

import static io.agentjava.store.Json.*;

import io.agentjava.api.ApiException;
import io.agentjava.config.ProjectConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteDataSource;

@Component
public class Store {
  public final JdbcTemplate db;
  private final TransactionTemplate tx;

  public Store(ProjectConfig config) {
    try {
      Files.createDirectories(config.database().getParent());
      SQLiteDataSource ds = new SQLiteDataSource();
      ds.setUrl("jdbc:sqlite:" + config.database());
      ds.getConfig().setBusyTimeout(10000);
      ds.getConfig().enforceForeignKeys(true);
      db = new JdbcTemplate(ds);
      db.execute("PRAGMA journal_mode=WAL");
      db.execute(
          "CREATE TABLE IF NOT EXISTS schema_migrations(version INTEGER PRIMARY KEY, applied_at"
              + " TEXT NOT NULL)");
      tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
      migrate();
    } catch (Exception e) {
      throw new IllegalStateException("SQLite 初始化失败", e);
    }
  }

  /** 扫描 classpath 下 db/migration/V*.sql，按版本号升序执行未应用的迁移。 */
  private void migrate() throws IOException {
    var migrations = new TreeMap<Integer, Resource>();
    var versionPattern = Pattern.compile("V(\\d+)\\.sql$");
    for (var resource :
        new PathMatchingResourcePatternResolver(Store.class.getClassLoader())
            .getResources("classpath*:db/migration/V*.sql")) {
      String filename = resource.getFilename();
      if (filename == null) continue;
      var matcher = versionPattern.matcher(filename);
      if (!matcher.find()) continue;
      if (migrations.put(Integer.parseInt(matcher.group(1)), resource) != null)
        throw new IllegalStateException("迁移版本重复：" + filename);
    }
    for (var entry : migrations.entrySet()) {
      int version = entry.getKey();
      if (db.queryForObject(
              "SELECT count(*) FROM schema_migrations WHERE version=?", Integer.class, version)
          != 0) continue;
      String sql =
          new String(
              entry.getValue().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
      tx.executeWithoutResult(
          status -> {
            for (String statement : statements(sql))
              if (!statement.isBlank()) db.execute(statement);
            db.update("INSERT INTO schema_migrations VALUES(?,?)", version, now());
          });
    }
  }

  /** 按分号切分 SQL；触发器 BEGIN ... END 内部的语句不被拆开。 */
  static List<String> statements(String sql) {
    List<String> out = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    int depth = 0;
    for (String part : sql.split(";")) {
      if (current.length() == 0 && part.isBlank()) continue;
      current.append(part).append(';');
      String head = part.toUpperCase(Locale.ROOT);
      if (head.matches("(?s).*\\bBEGIN\\b.*")) depth++;
      if (head.matches("(?s).*\\bEND\\b.*")) depth--;
      if (depth <= 0) {
        depth = 0;
        out.add(current.toString());
        current.setLength(0);
      }
    }
    if (!current.toString().isBlank()) out.add(current.toString());
    return out;
  }

  public synchronized Map<String, Object> put(
      String kind, String owner, String parent, Map<String, Object> value) {
    if (owner.isBlank() || s(value, "id").isBlank())
      throw new IllegalArgumentException("scope/id 缺失");
    value.put("ownerUserId", owner);
    String stamp = now();
    int changed =
        db.update(
            "INSERT INTO resources(kind,id,owner,parent,data,created_at,updated_at)"
                + " VALUES(?,?,?,?,?,?,?) ON CONFLICT(kind,id) DO UPDATE SET"
                + " data=excluded.data,updated_at=excluded.updated_at WHERE"
                + " resources.owner=excluded.owner",
            kind,
            s(value, "id"),
            owner,
            parent,
            encode(value),
            stamp,
            stamp);
    if (changed != 1) throw new ApiException("AUTH_FORBIDDEN");
    return value;
  }

  public Map<String, Object> get(String kind, String owner, String id) {
    var rows =
        db.queryForList(
            "SELECT data FROM resources WHERE kind=? AND owner=? AND id=?", kind, owner, id);
    if (rows.isEmpty()) throw new ApiException("AUTH_FORBIDDEN");
    return decode((String) rows.get(0).get("data"));
  }

  public List<Map<String, Object>> list(String kind, String owner, String parent) {
    var rows =
        parent == null
            ? db.queryForList(
                "SELECT data FROM resources WHERE kind=? AND owner=? ORDER BY updated_at DESC,id",
                kind,
                owner)
            : db.queryForList(
                "SELECT data FROM resources WHERE kind=? AND owner=? AND parent=? ORDER BY"
                    + " created_at,id",
                kind,
                owner,
                parent);
    return rows.stream().map(r -> decode((String) r.get("data"))).toList();
  }

  public List<Map<String, Object>> page(
      String kind, String owner, String parent, String timeField, int limit, int offset) {
    return page(kind, owner, parent, timeField, limit, offset, "");
  }

  /** 附加过滤仅供内部常量使用，禁止拼接用户输入。多个过滤条件按 AND 组合。 */
  public List<Map<String, Object>> page(
      String kind,
      String owner,
      String parent,
      String timeField,
      int limit,
      int offset,
      String... filters) {
    StringBuilder where = new StringBuilder();
    for (String filter : filters)
      if (filter != null && !filter.isBlank())
        where.append(where.length() == 0 ? "" : " AND ").append(filter);
    String order = timeField == null ? "updated_at" : "julianday(json_extract(data, ?))";
    var args = new ArrayList<Object>(List.of(kind, owner));
    String sql =
        "SELECT data FROM resources WHERE kind=? AND owner=?"
            + (parent == null ? "" : " AND parent=?")
            + (where.length() == 0 ? "" : " AND " + where)
            + " ORDER BY " + order + " DESC,id LIMIT ? OFFSET ?";
    if (parent != null) args.add(parent);
    if (timeField != null) args.add(timeField);
    args.add(Math.max(1, limit));
    args.add(Math.max(0, offset));
    return db.queryForList(sql, args.toArray()).stream()
        .map(r -> decode((String) r.get("data")))
        .toList();
  }

  public <T> T inTransaction(Supplier<T> work) {
    return tx.execute(status -> work.get());
  }

  public Map<String, Map<String, Object>> getMany(
      String kind, String owner, Collection<String> ids) {
    if (ids.isEmpty()) return Map.of();
    String marks = String.join(",", Collections.nCopies(ids.size(), "?"));
    var args = new ArrayList<Object>(List.of(kind, owner));
    args.addAll(ids);
    var out = new LinkedHashMap<String, Map<String, Object>>();
    for (var row :
        db.queryForList(
            "SELECT id,data FROM resources WHERE kind=? AND owner=? AND id IN (" + marks + ")",
            args.toArray()))
      out.put(str(row.get("id")), decode(str(row.get("data"))));
    return out;
  }

  public void delete(String kind, String owner, String id) {
    get(kind, owner, id);
    db.update("DELETE FROM resources WHERE kind=? AND owner=? AND id=?", kind, owner, id);
  }

  public void children(String owner, String parent) {
    db.update("DELETE FROM resources WHERE owner=? AND parent=?", owner, parent);
  }
}
