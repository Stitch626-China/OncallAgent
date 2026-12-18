package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 后端集成测试共享装配：临时配置、SQLite、服务与 MockMvc。 */
abstract class BackendTestSupport {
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

  interface Check {
    boolean ready();
  }

  void await(Check check) throws Exception {
    long end = System.nanoTime() + 15_000_000_000L;
    while (!check.ready() && System.nanoTime() < end) Thread.sleep(100);
    assertTrue(check.ready());
  }
}
