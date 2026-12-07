package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TokenWindowMemoryTest {

    @Test
    void keepsEverythingWhileUnderTheBudget() {
        TokenWindowMemory memory = new TokenWindowMemory(1_000);
        memory.remember("Quanto ha perso Monza?", "Il 10,61%.");
        memory.remember("E Seregno?", "Cresce del 10%.");
        assertEquals(4, memory.size());
        List<ChatMessage> h = memory.history();
        assertEquals("user", h.get(0).role());
        assertEquals("assistant", h.get(1).role());
        assertEquals("E Seregno?", h.get(2).content());
    }

    @Test
    void dropsTheOldestWholeExchangesWhenOverBudget() {
        TokenWindowMemory memory = new TokenWindowMemory(100);
        memory.remember("a".repeat(100), "b".repeat(100));          // ~58 token
        memory.remember("c".repeat(100), "d".repeat(100));          // il totale supera 100: il primo scambio esce
        assertEquals(2, memory.size());
        assertEquals("c".repeat(100), memory.history().get(0).content());
        assertEquals("user", memory.history().get(0).role(), "mai una risposta senza la sua domanda");
    }

    @Test
    void messageCountFollowsTheBudgetNotTheNumberOfMessages() {
        TokenWindowMemory memory = new TokenWindowMemory(200);
        List<Integer> sizes = new java.util.ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            memory.remember("domanda " + i, "r".repeat(i * 40));
            sizes.add(memory.size());
        }
        assertTrue(sizes.get(2) > sizes.get(0), "all'inizio la memoria cresce: " + sizes);
        assertTrue(sizes.get(9) < sizes.get(3), "con risposte lunghe cala: " + sizes);
        assertTrue(memory.tokens() <= 200 || memory.size() == 2);
    }

    @Test
    void theLastExchangeIsAlwaysKeptEvenIfItAloneExceedsTheBudget() {
        TokenWindowMemory memory = new TokenWindowMemory(10);
        memory.remember("domanda", "x".repeat(2_000));
        assertEquals(2, memory.size());
        assertTrue(memory.tokens() > 10);
    }

    @Test
    void estimateIsAboutAQuarterOfTheCharactersPlusOverhead() {
        assertEquals(104, TokenWindowMemory.estimateTokens(ChatMessage.user("x".repeat(400))));
    }

    @Test
    void anInvalidBudgetIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TokenWindowMemory(0));
    }

    @Test
    void historyIsASnapshot() {
        TokenWindowMemory memory = new TokenWindowMemory(1_000);
        memory.remember("a", "b");
        List<ChatMessage> before = memory.history();
        memory.remember("c", "d");
        assertEquals(2, before.size());
    }
}
