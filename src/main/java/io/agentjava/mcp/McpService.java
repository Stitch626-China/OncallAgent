package io.agentjava.mcp;

import static io.agentjava.store.Json.*;

import io.agentjava.api.ApiException;
import io.agentjava.config.ProjectConfig;
import io.agentjava.store.Store;
import io.agentscope.core.tool.mcp.*;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class McpService {
  private final Store store;
  private final ProjectConfig config;
  private final Map<String, CatalogEntry> catalog = new java.util.concurrent.ConcurrentHashMap<>();

  private record CatalogEntry(List<Map<String, Object>> tools, long expiresAt) {}

  public McpService(Store store, ProjectConfig config) {
    this.store = store;
    this.config = config;
  }

  public static class ToolFailure extends RuntimeException {
    public final boolean retryable;

    ToolFailure(String message, boolean retryable, Throwable cause) {
      super(message, cause);
      this.retryable = retryable;
    }
  }

  public int toolTimeoutSeconds(Map<String, Object> connection, String tool) {
    int connectionTimeout = Math.max(1, n(connection.get("timeoutSeconds")));
    int toolTimeout = n(map(config.section("mcp").get("toolTimeoutSeconds")).get(tool));
    return Math.min(300, Math.max(connectionTimeout, toolTimeout));
  }

  private static String toolError(Object result) {
    var messages = new ArrayList<String>();
    for (var block : maps(decode(encode(result)).get("content"))) {
      String text = s(block, "text");
      try {
        var error = decode(text);
        if (!s(error, "message").isBlank()) text = s(error, "message");
      } catch (IllegalArgumentException ignored) {
      }
      if (!text.isBlank()) messages.add(text);
    }
    String message = String.join("；", messages);
    if (message.isBlank()) message = "工具未提供错误详情";
    return message.substring(0, Math.min(2000, message.length()));
  }

  private static boolean timedOut(Throwable error) {
    Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause())
      if (cause instanceof java.util.concurrent.TimeoutException) return true;
    return false;
  }

  public List<Map<String, Object>> list(String owner) {
    return store.list("mcp", owner, "");
  }

  public Map<String, Object> save(String owner, String id, Map<String, Object> req) {
    String url = s(req, "url"), transport = s(req, "transport");
    try {
      URI u = URI.create(url);
      if (!Set.of("http", "https").contains(u.getScheme())
          || u.getHost() == null
          || u.getUserInfo() != null) throw new Exception();
    } catch (Exception e) {
      throw new ApiException("VALIDATION_INVALID_ARGUMENT");
    }
    if (s(req, "name").isBlank()
        || !Set.of("sse", "streamable_http").contains(transport)
        || n(req.get("timeoutSeconds")) < 1
        || n(req.get("timeoutSeconds")) > 300
        || n(req.get("retries")) < 0
        || n(req.get("retries")) > 5) throw new ApiException("VALIDATION_INVALID_ARGUMENT");
    if (!id.isEmpty()) store.get("mcp", owner, id);
    var v = new LinkedHashMap<>(req);
    v.putAll(
        obj(
            "id",
            id.isEmpty() ? id("mcp") : id,
            "lastCheck",
            null,
            "createdAt",
            id.isEmpty() ? now() : store.get("mcp", owner, id).get("createdAt"),
            "updatedAt",
            now()));
    var saved = store.put("mcp", owner, "", v);
    invalidate(owner, s(saved, "id"));
    return saved;
  }

  public void invalidate(String owner, String id) {
    catalog.remove(owner + "|" + id);
  }

  private void remember(String owner, String id, List<Map<String, Object>> tools) {
    long ttl = Math.max(0, config.number("mcp", "catalogCacheSeconds", 60)) * 1000L;
    if (ttl <= 0) return;
    long now = System.currentTimeMillis();
    if (catalog.size() > 256) {
      catalog.entrySet().removeIf(e -> e.getValue().expiresAt <= now);
      if (catalog.size() > 512) catalog.clear();
    }
    catalog.put(owner + "|" + id, new CatalogEntry(tools, now + ttl));
  }

  private List<Map<String, Object>> catalog(String owner, Map<String, Object> connection) {
    long ttl = Math.max(0, config.number("mcp", "catalogCacheSeconds", 60)) * 1000L;
    String key = owner + "|" + s(connection, "id");
    var hit = catalog.get(key);
    if (ttl > 0 && hit != null && hit.expiresAt > System.currentTimeMillis()) return hit.tools;
    var tools = discover(connection);
    remember(owner, s(connection, "id"), tools);
    return tools;
  }

  public McpClientWrapper connect(Map<String, Object> c) {
    var b =
        McpClientBuilder.create(s(c, "name"))
            .timeout(Duration.ofSeconds(Math.max(1, n(c.get("timeoutSeconds")))))
            .initializationTimeout(Duration.ofSeconds(Math.max(1, n(c.get("timeoutSeconds")))));
    if (s(c, "transport").equals("sse")) b.sseTransport(s(c, "url"));
    else b.streamableHttpTransport(s(c, "url"));
    var client = b.buildSync();
    try {
      client.initialize().block(Duration.ofSeconds(Math.max(1, n(c.get("timeoutSeconds")))));
      return client;
    } catch (RuntimeException e) {
      client.close();
      throw e;
    }
  }

  public List<Map<String, Object>> discover(Map<String, Object> c) {
    for (int attempt = 0; ; attempt++) {
      try (var client = connect(c)) {
        return client.listTools().block().stream()
            .map(
                t ->
                    obj(
                        "name",
                        t.name(),
                        "description",
                        t.description() == null ? "" : t.description(),
                        "inputSchema",
                        decode(encode(t.inputSchema())),
                        "serverName",
                        s(c, "name")))
            .toList();

      } catch (Exception error) {
        if (attempt >= n(c.get("retries")) || Thread.currentThread().isInterrupted())
          throw new IllegalStateException("MCP工具发现失败", error);
      }
    }
  }

  public Map<String, Object> check(String owner, String id) {
    var c = store.get("mcp", owner, id);
    invalidate(owner, id);
    List<Map<String, Object>> tools = List.of();
    String error = null;
    try {
      tools = discover(c);
      remember(owner, id, tools);
    } catch (Exception e) {
      error = "MCP 连接失败，请检查地址与服务";
    }
    c.put(
        "lastCheck",
        obj(
            "ok",
            error == null,
            "toolCount",
            tools.size(),
            "tools",
            tools,
            "error",
            error,
            "checkedAt",
            now()));
    store.put("mcp", owner, "", c);
    return obj("connection", c, "tools", tools);
  }

  public Map<String, Map<String, Object>> tools(String owner) {
    var out = new LinkedHashMap<String, Map<String, Object>>();
    for (var c : list(owner)) {
      if (!Boolean.TRUE.equals(c.get("enabled"))) continue;
      for (var t : catalog(owner, c)) {
        String name = s(t, "name");
        if (out.containsKey(name)
            || Set.of("knowledge_retrieval", "get_current_time", "load_skill").contains(name))
          throw new ApiException("BUSINESS_CONFLICT", "MCP 工具名称冲突");
        var v = new LinkedHashMap<>(t);
        v.put("connection", c);
        out.put(name, v);
      }
    }
    return out;
  }

  public String call(Map<String, Object> tool, Map<String, Object> args) {
    var c = new LinkedHashMap<>(map(tool.get("connection")));
    int timeout = toolTimeoutSeconds(c, s(tool, "name"));
    c.put("timeoutSeconds", timeout);
    for (int attempt = 0; ; attempt++) {
      try (var client = connect(c)) {
        var result = client.callTool(s(tool, "name"), args).block();
        if (Boolean.TRUE.equals(result.isError())) {
          String error = toolError(result);
          boolean retryable = !error.matches("(?is).*(QueryError|SyntaxError|InvalidParameter|UnknownTool).*");
          throw new ToolFailure("MCP 工具返回错误：" + error, retryable, null);
        }
        return encode(result);
      } catch (Exception e) {
        if (e instanceof java.util.concurrent.CancellationException) throw e;
        if (e instanceof ToolFailure failure && !failure.retryable) throw failure;
        if (attempt >= n(c.get("retries")) || Thread.currentThread().isInterrupted())
          throw timedOut(e)
              ? new ToolFailure(s(tool, "name") + " 调用超时（" + timeout + " 秒），请检查MCP服务或提高该工具超时配置", true, e)
              : new ToolFailure("MCP 工具执行失败：" + config.safe(e), true, e);
      }
    }
  }
}
