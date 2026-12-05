package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConversationTest {

    @Test
    void sendsSystemPromptAndPreviousExchanges() {
        FakeLlm llm = new FakeLlm("uno", "due");
        Conversation c = new Conversation(llm, "regole", 5);
        c.send("a");
        c.send("b");
        assertEquals(List.of("system", "user", "assistant", "user"),
                llm.requests.get(1).stream().map(ChatMessage::role).toList());
        assertEquals(4, c.size());
    }

    @Test
    void theWindowDropsWholeExchanges() {
        FakeLlm llm = new FakeLlm("uno", "due", "tre");
        Conversation c = new Conversation(llm, "regole", 1);
        c.send("a");
        c.send("b");
        c.send("c");
        assertEquals(List.of("regole", "b", "due", "c"),
                llm.requests.get(2).stream().map(ChatMessage::content).toList());
        assertEquals(2, c.size());
        c.reset();
        assertEquals(0, c.size());
    }

    @Test
    void aFailedCallLeavesTheHistoryUntouched() {
        LlmClient broken = messages -> {
            throw new LlmException("giù", 500, null);
        };
        Conversation c = new Conversation(broken, "regole", 3);
        assertThrows(LlmException.class, () -> c.send("a"));
        assertEquals(0, c.size());
    }

    @Test
    void rolesAreChecked() {
        assertThrows(IllegalArgumentException.class, () -> new ChatMessage("tool", "x"));
        assertThrows(NullPointerException.class, () -> ChatMessage.user(null));
    }
}
