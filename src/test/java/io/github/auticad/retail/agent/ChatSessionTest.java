package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChatSessionTest {

    private final List<List<ChatMessage>> histories = new ArrayList<>();

    private AgentRunner runner(boolean complete) {
        return (question, history) -> {
            histories.add(history);
            return new AgentResult("risposta a " + question, List.of(), 1, 10, 5, complete);
        };
    }

    @Test
    void theFollowUpSeesThePreviousExchange() {
        ChatSession session = new ChatSession(runner(true), new TokenWindowMemory(1_000));
        session.ask("Quanto ha perso Monza a novembre?");
        session.ask("E Seregno?");
        assertEquals(0, histories.get(0).size());
        assertEquals(2, histories.get(1).size());
        assertEquals("Quanto ha perso Monza a novembre?", histories.get(1).get(0).content());
        assertEquals("risposta a Quanto ha perso Monza a novembre?", histories.get(1).get(1).content());
    }

    @Test
    void anIncompleteAnswerIsNotRemembered() {
        ChatSession session = new ChatSession(runner(false), new TokenWindowMemory(1_000));
        session.ask("domanda");
        session.ask("altra");
        assertEquals(0, histories.get(1).size());
    }

    @Test
    void separateSessionsDoNotShareMemory() {
        ChatSession rossi = new ChatSession(runner(true), new TokenWindowMemory(1_000));
        ChatSession bianchi = new ChatSession(runner(true), new TokenWindowMemory(1_000));
        rossi.ask("Monza?");
        bianchi.ask("E Seregno?");
        assertEquals(0, histories.get(1).size());
    }

    @Test
    void aFailingSummaryDoesNotLoseTheAnswer() {
        var failing = new SummaryMemory((messages) -> {
            throw new io.github.auticad.retail.ai.LlmException("HTTP 500", 500, null);
        }, 1);
        ChatSession session = new ChatSession(runner(true), failing);
        session.ask("uno");
        session.ask("due");
        AgentResult third = session.ask("tre");      // qui la compressione fallisce, ma la risposta c'è
        assertEquals("risposta a tre", third.answer());
        assertEquals(6, failing.history().size());   // gli scambi non sono andati persi
    }
}
