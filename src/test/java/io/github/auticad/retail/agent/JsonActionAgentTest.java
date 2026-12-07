package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.FakeLlm;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonActionAgentTest {

    private final FakeRetailData data = new FakeRetailData();

    private JsonActionAgent agent(FakeLlm llm, int maxSteps) {
        return new JsonActionAgent(llm, new RetailTools(data).all(), "Sei un analista.", maxSteps, null);
    }

    @Test
    void usesAToolThenAnswers() {
        FakeLlm llm = new FakeLlm(
                "{\"action\":\"month_over_month\",\"input\":{\"month\":\"2026-11\",\"store_id\":\"S1\"}}",
                "{\"action\":\"final\",\"answer\":\"Monza ha perso il 10,61%.\"}");
        AgentResult r = agent(llm, 5).run("Quanto ha perso Monza a novembre?");
        assertEquals("Monza ha perso il 10,61%.", r.answer());
        assertTrue(r.complete());
        assertEquals(2, r.modelCalls());
        assertEquals(1, r.toolCalls());
        assertTrue(llm.lastUserMessage().startsWith("Risultato di month_over_month: "), llm.lastUserMessage());
        assertTrue(llm.lastUserMessage().contains("-10.61"), llm.lastUserMessage());
    }

    @Test
    void theSystemPromptDescribesFormatAndTools() {
        FakeLlm llm = new FakeLlm("{\"action\":\"final\",\"answer\":\"ok\"}");
        agent(llm, 3).run("domanda");
        String system = llm.requests.get(0).get(0).content();
        assertTrue(system.contains("Sei un analista."));
        assertTrue(system.contains("{\"action\": \"final\""), system);
        assertTrue(system.contains("- month_over_month:"), system);
        assertTrue(system.contains("\"month\""), "i parametri sono elencati: " + system);
    }

    @Test
    void aReplyThatIsNotJsonIsAnsweredWithAnErrorAndRetried() {
        FakeLlm llm = new FakeLlm(
                "Certo! Ecco la risposta: Monza ha perso.",
                "{\"action\":\"final\",\"answer\":\"Monza ha perso.\"}");
        AgentResult r = agent(llm, 5).run("domanda");
        assertTrue(r.complete());
        assertEquals("Monza ha perso.", r.answer());
        assertTrue(llm.lastUserMessage().startsWith("Errore: JSON non valido"), llm.lastUserMessage());
    }

    @Test
    void markdownFencesAreAccepted() {
        FakeLlm llm = new FakeLlm("```json\n{\"action\":\"final\",\"answer\":\"ok\"}\n```");
        assertEquals("ok", agent(llm, 3).run("domanda").answer());
    }

    @Test
    void anUnknownActionIsReportedToTheModel() {
        FakeLlm llm = new FakeLlm("{\"action\":\"cancella_tutto\",\"input\":{}}", "{\"action\":\"final\",\"answer\":\"ok\"}");
        agent(llm, 5).run("domanda");
        assertTrue(llm.requests.get(1).stream().anyMatch(m -> m.content().contains("strumento sconosciuto: cancella_tutto")));
    }

    @Test
    void finalWithoutAnswerAsksAgain() {
        FakeLlm llm = new FakeLlm("{\"action\":\"final\"}", "{\"action\":\"final\",\"answer\":\"ok\"}");
        AgentResult r = agent(llm, 5).run("domanda");
        assertEquals("ok", r.answer());
        assertTrue(llm.requests.get(1).stream().anyMatch(m -> m.content().contains("manca il campo")));
    }

    @Test
    void aTruncatedReplyIsNotParsed() {
        FakeLlm llm = new FakeLlm().then("{\"action\":\"final\",\"ans", "length").then("{\"action\":\"final\",\"answer\":\"ok\"}", "stop");
        AgentResult r = agent(llm, 5).run("domanda");
        assertEquals("ok", r.answer());
        assertTrue(llm.requests.get(1).stream().anyMatch(m -> m.content().contains("limite di token")));
    }

    @Test
    void stopsAtMaxSteps() {
        FakeLlm llm = new FakeLlm("{\"action\":\"list_stores\",\"input\":{}}", "{\"action\":\"list_stores\",\"input\":{}}");
        AgentResult r = agent(llm, 2).run("domanda");
        assertFalse(r.complete());
        assertEquals(2, llm.calls());
        assertTrue(r.answer().contains("entro 2 passi"));
    }

    @Test
    void historyIsSentBeforeTheQuestion() {
        FakeLlm llm = new FakeLlm("{\"action\":\"final\",\"answer\":\"ok\"}");
        agent(llm, 3).run("E Seregno?", List.of(ChatMessage.user("Monza?"), ChatMessage.assistant("-10%")));
        List<ChatMessage> req = llm.requests.get(0);
        assertEquals(4, req.size());
        assertEquals("Monza?", req.get(1).content());
        assertEquals("E Seregno?", req.get(3).content());
    }
}
