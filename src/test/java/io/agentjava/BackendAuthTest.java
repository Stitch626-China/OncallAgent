package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.api.ApiException;
import io.agentjava.api.Protocol;
import io.agentjava.auth.AuthService;
import io.agentjava.config.ProjectConfig;
import io.agentjava.store.Store;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BackendAuthTest extends BackendTestSupport {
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
  void jsonDeepMergeNoEnvironmentSource() {
    assertEquals(
        encode(obj("a", obj("b", 1, "c", 3))),
        encode(ProjectConfig.merge(obj("a", obj("b", 1, "c", 2)), obj("a", obj("c", 3)))));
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
}
