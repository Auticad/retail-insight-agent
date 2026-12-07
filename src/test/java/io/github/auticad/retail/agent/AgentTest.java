package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.auticad.retail.ai.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentTest {

    private final FakeRetailData data = new FakeRetailData();
    private final List<AgentStep> traced = new ArrayList<>();

    private Agent agent(FakeToolLlm llm, int maxTurns) {
        return new Agent(llm, new RetailTools(data).all(), "Sei un analista.", maxTurns, traced::add);
    }

    @Test
    void aDirectAnswerNeedsOneModelCallAndNoTools() {
        FakeToolLlm llm = new FakeToolLlm().text("Ciao!");
        AgentResult r = agent(llm, 5).run("Ciao");
        assertEquals("Ciao!", r.answer());
        assertTrue(r.complete());
        assertEquals(1, r.modelCalls());
        assertEquals(0, r.toolCalls());
        assertEquals(List.of("list_stores", "monthly_revenue", "month_over_month", "top_products_by_margin", "margin_by_category"),
                llm.offeredTools.get(0));
    }

    @Test
    void theToolProtocolIsRespectedInTheHistory() {
        FakeToolLlm llm = new FakeToolLlm()
                .call("call_1", "month_over_month", "{\"month\": \"2026-11\", \"store_id\": \"S1\"}")
                .text("Monza ha perso il 10,61%.");
        AgentResult r = agent(llm, 5).run("Quanto ha perso Monza a novembre?");

        assertEquals("Monza ha perso il 10,61%.", r.answer());
        assertEquals(2, r.modelCalls());
        assertEquals(1, r.toolCalls());
        // la seconda chiamata contiene: system, user, assistant con tool_calls, tool con lo stesso id
        ArrayNode second = llm.requests.get(1);
        assertEquals(4, second.size());
        assertEquals("system", second.get(0).path("role").asText());
        assertEquals("user", second.get(1).path("role").asText());
        assertEquals("assistant", second.get(2).path("role").asText());
        assertEquals("call_1", second.get(2).path("tool_calls").get(0).path("id").asText());
        JsonNode tool = second.get(3);
        assertEquals("tool", tool.path("role").asText());
        assertEquals("call_1", tool.path("tool_call_id").asText());
        assertTrue(tool.path("content").asText().contains("-10.61"), tool.path("content").asText());
        assertEquals(200, r.inputTokens());
        assertEquals(40, r.outputTokens());
    }

    @Test
    void severalToolCallsInOneTurnGetOneResultEach() {
        FakeToolLlm llm = new FakeToolLlm()
                .calls(new ToolCall("a", "list_stores", "{}"), new ToolCall("b", "margin_by_category", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}"))
                .text("fatto");
        agent(llm, 5).run("domanda");
        ArrayNode second = llm.requests.get(1);
        assertEquals(5, second.size());
        assertEquals("a", second.get(3).path("tool_call_id").asText());
        assertEquals("b", second.get(4).path("tool_call_id").asText());
    }

    @Test
    void invalidArgumentsGoBackToTheModelWhichCorrectsThem() {
        FakeToolLlm llm = new FakeToolLlm()
                .call("1", "month_over_month", "{\"month\": \"novembre\"}")
                .call("2", "month_over_month", "{\"month\": \"2026-11\"}")
                .text("ok");
        AgentResult r = agent(llm, 5).run("domanda");
        assertTrue(r.complete());
        String firstResult = llm.requests.get(1).get(3).path("content").asText();
        assertTrue(firstResult.contains("non è un mese valido"), firstResult);
        assertTrue(firstResult.contains("2026-11"), "il messaggio spiega come correggere: " + firstResult);
        assertTrue(traced.stream().anyMatch(s -> s.kind().equals("errore") && s.name().equals("month_over_month")));
    }

    @Test
    void unknownToolAndMalformedJsonAreReportedNotThrown() {
        FakeToolLlm llm = new FakeToolLlm()
                .call("1", "drop_table", "{}")
                .call("2", "list_stores", "{non json")
                .text("ok");
        AgentResult r = agent(llm, 5).run("domanda");
        assertTrue(r.complete());
        assertTrue(llm.requests.get(1).get(3).path("content").asText().contains("strumento sconosciuto: drop_table"));
        assertTrue(llm.requests.get(2).get(5).path("content").asText().contains("non sono JSON valido"));
    }

    @Test
    void aBrokenDatabaseGivesTheModelAGenericErrorAndKeepsTheDetailInTheTrace() {
        data.broken = true;
        FakeToolLlm llm = new FakeToolLlm().call("1", "list_stores", "{}").text("Non riesco a leggere i dati.");
        AgentResult r = agent(llm, 5).run("domanda");
        assertTrue(r.complete());
        String toModel = llm.requests.get(1).get(3).path("content").asText();
        assertTrue(toModel.contains("non è riuscito"), toModel);
        assertFalse(toModel.contains("connessione rifiutata"), toModel);
        assertTrue(r.steps().stream().anyMatch(s -> s.kind().equals("errore") && s.detail().contains("DatabaseException")));
    }

    @Test
    void theLoopStopsAtMaxTurns() {
        FakeToolLlm llm = new FakeToolLlm();
        for (int i = 0; i < 3; i++) {
            llm.call("c" + i, "list_stores", "{}");
        }
        AgentResult r = agent(llm, 3).run("domanda");
        assertFalse(r.complete());
        assertEquals(3, r.modelCalls());
        assertEquals(3, llm.calls());
        assertTrue(r.answer().contains("entro 3 passi"), r.answer());
    }

    @Test
    void anEmptyAnswerIsNotAnAnswer() {
        AgentResult r = agent(new FakeToolLlm().text("  "), 3).run("domanda");
        assertFalse(r.complete());
        assertTrue(r.answer().contains("non ha prodotto"));
    }

    @Test
    void aTruncatedAnswerIsFlagged() {
        AgentResult r = agent(new FakeToolLlm().truncatedText("La risposta è inco"), 3).run("domanda");
        assertFalse(r.complete());
        assertTrue(r.answer().contains("interrotta"));
    }

    @Test
    void historyIsSentBetweenTheSystemPromptAndTheQuestion() {
        FakeToolLlm llm = new FakeToolLlm().text("Seregno è a +10%.");
        agent(llm, 3).run("E Seregno?", List.of(ChatMessage.user("Quanto ha perso Monza?"), ChatMessage.assistant("Il 10,61%.")));
        ArrayNode req = llm.requests.get(0);
        assertEquals(4, req.size());
        assertEquals("Quanto ha perso Monza?", req.get(1).path("content").asText());
        assertEquals("E Seregno?", req.get(3).path("content").asText());
    }

    @Test
    void theTracerSeesEveryStepInOrder() {
        FakeToolLlm llm = new FakeToolLlm().call("1", "list_stores", "{}").text("ok");
        agent(llm, 3).run("domanda");
        assertEquals(List.of("strumento", "risultato", "modello"), traced.stream().map(AgentStep::kind).toList());
    }

    @Test
    void constructorRejectsAnInvalidLimit() {
        assertThrows(IllegalArgumentException.class, () -> agent(new FakeToolLlm(), 0));
    }
}
