package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.api.ApiException;
import io.agentjava.api.Protocol;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BackendJobsTest extends BackendTestSupport {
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
}
