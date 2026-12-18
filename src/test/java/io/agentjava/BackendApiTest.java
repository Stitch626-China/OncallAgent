package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.api.Protocol;
import io.agentjava.mcp.McpService;
import java.util.*;
import org.junit.jupiter.api.Test;

class BackendApiTest extends BackendTestSupport {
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
}
