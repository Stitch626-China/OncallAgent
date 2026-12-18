package io.agentjava;

import static io.agentjava.store.Json.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.agentjava.api.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

class BackendChatTest extends BackendTestSupport {
  @Test
  void chatPersistMemoryDoesNotDeleteHistory() throws Exception {
    String id = s(chat.create(alice, obj()), "id");
    for (int i = 0; i < 10; i++)
      chat.append(alice, id, i % 2 == 0 ? "user" : "assistant", "Java 第" + i + "轮", obj());
    assertEquals(10, chat.messages(alice, id).size());
    var compact = chat.compact(alice, id);
    assertEquals(4, n(map(compact.get("memory")).get("compactedMessageCount")));
    assertEquals(10, chat.messages(alice, id).size());
    assertThrows(ApiException.class, () -> chat.detail(bob, id));
    mvc.perform(
            put("/chat/sessions/" + id + "/memory")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content("{\"mode\":\"manual\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.memory.mode").value("manual"));
    assertEquals(10, n(chat.clear(alice, id, false).get("deletedMessages")));
    assertEquals(0, chat.messages(alice, id).size());
  }

  @Test
  void skillProgressiveLoadingAndFeedbackScope() {
    var skill =
        assets.skill(
            alice,
            "SKILL.md",
            "---\nname: java-check\ndescription: 验收知识\n---\n\nSECRET_SKILL_BODY");
    var c = assets.configuration(alice);
    assets.select(
        alice,
        obj(
            "systemPromptId",
            map(c.get("selection")).get("systemPromptId"),
            "skillIds",
            List.of(skill.get("id"))));
    assertFalse(assets.system(alice).contains("SECRET_SKILL_BODY"));
    assertTrue(assets.load(alice, "java-check").contains("SECRET_SKILL_BODY"));
    assertThrows(ApiException.class, () -> assets.load(bob, s(skill, "id")));
    String sid = s(chat.create(alice, obj()), "id");
    var msg =
        map(
            chat.append(
                    alice, sid, "assistant", "回答", obj("citations", List.of(obj("id", "source-1"))))
                .get("message"));
    var f =
        feedback.upsert(
            alice,
            obj(
                "targetType",
                "citation",
                "targetId",
                msg.get("id"),
                "subjectId",
                "source-1",
                "rating",
                "positive"));
    var updated =
        feedback.upsert(
            alice,
            obj(
                "targetType",
                "citation",
                "targetId",
                msg.get("id"),
                "subjectId",
                "source-1",
                "rating",
                "negative"));
    assertEquals(f.get("id"), updated.get("id"));
    assertThrows(
        ApiException.class,
        () ->
            feedback.upsert(
                bob,
                obj(
                    "targetType",
                    "chat_message",
                    "targetId",
                    msg.get("id"),
                    "rating",
                    "positive")));
    assertThrows(
        ApiException.class,
        () ->
            feedback.upsert(
                alice,
                obj(
                    "targetType",
                    "citation",
                    "targetId",
                    msg.get("id"),
                    "subjectId",
                    "invented",
                    "rating",
                    "positive")));
  }
}
