package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReactAgentTest {

    private final FakeRetailData data = new FakeRetailData();

    private ReactAgent agent(FakeToolLlm llm, int maxSteps) {
        return new ReactAgent(llm, new RetailTools(data).all(), "Sei un analista.", maxSteps, null);
    }

    @Test
    void completesAThoughtActionObservationCycle() {
        FakeToolLlm llm = new FakeToolLlm()
                .text("Thought: mi serve il mese\nAction: month_over_month\nAction Input: {\"month\": \"2026-11\", \"store_id\": \"S1\"}")
                .text("Thought: ho i dati\nFinal Answer: Monza ha perso il 10,61%.");
        AgentResult r = agent(llm, 5).run("Quanto ha perso Monza a novembre?");
        assertEquals("Monza ha perso il 10,61%.", r.answer());
        assertTrue(r.complete());
        assertEquals(1, r.toolCalls());
        String transcript = llm.requests.get(1).get(1).path("content").asText();
        assertTrue(transcript.contains("Domanda: Quanto ha perso Monza a novembre?"), transcript);
        assertTrue(transcript.contains("Observation: ["), transcript);
        assertTrue(transcript.contains("-10.61"), transcript);
    }

    @Test
    void theStopSequenceIsSentWithoutNativeTools() {
        FakeToolLlm llm = new FakeToolLlm().text("Final Answer: ok");
        agent(llm, 3).run("domanda");
        assertEquals(List.of("Observation:"), llm.stops.get(0));
        assertEquals(List.of(), llm.offeredTools.get(0), "in ReAct gli strumenti stanno nel prompt, non nel campo tools");
        assertTrue(llm.requests.get(0).get(0).path("content").asText().contains("- list_stores:"));
    }

    @Test
    void textAfterObservationIsInventedAndDiscarded() {
        // il servizio ha ignorato la stop sequence: il modello ha scritto da solo un risultato e una risposta finale
        FakeToolLlm llm = new FakeToolLlm()
                .text("Thought: devo leggere\nAction: month_over_month\nAction Input: {\"month\": \"2026-11\", \"store_id\": \"S1\"}\n"
                        + "Observation: [{\"revenue\": 1}]\nFinal Answer: Monza ha fatturato 1 euro.")
                .text("Final Answer: Monza ha perso il 10,61%.");
        AgentResult r = agent(llm, 5).run("domanda");
        assertEquals("Monza ha perso il 10,61%.", r.answer());
        assertEquals(1, r.toolCalls(), "l'azione è stata eseguita davvero");
        assertFalse(llm.requests.get(1).get(1).path("content").asText().contains("Monza ha fatturato 1 euro"));
    }

    @Test
    void anInvalidFormatGetsAnObservationAndAnotherChance() {
        FakeToolLlm llm = new FakeToolLlm().text("Non so cosa fare.").text("Final Answer: ok");
        AgentResult r = agent(llm, 5).run("domanda");
        assertEquals("ok", r.answer());
        assertTrue(llm.requests.get(1).get(1).path("content").asText().contains("Observation: formato non valido"));
    }

    @Test
    void toolErrorsBecomeObservations() {
        FakeToolLlm llm = new FakeToolLlm()
                .text("Action: month_over_month\nAction Input: {\"month\": \"novembre\"}")
                .text("Final Answer: ok");
        agent(llm, 5).run("domanda");
        assertTrue(llm.requests.get(1).get(1).path("content").asText().contains("non è un mese valido"));
    }

    @Test
    void actionWithoutInputRunsWithEmptyArguments() {
        FakeToolLlm llm = new FakeToolLlm().text("Action: list_stores").text("Final Answer: due negozi");
        AgentResult r = agent(llm, 5).run("domanda");
        assertTrue(r.complete());
        assertTrue(llm.requests.get(1).get(1).path("content").asText().contains("Monza"));
    }

    @Test
    void stopsAtMaxSteps() {
        FakeToolLlm llm = new FakeToolLlm().text("Action: list_stores\nAction Input: {}").text("Action: list_stores\nAction Input: {}");
        AgentResult r = agent(llm, 2).run("domanda");
        assertFalse(r.complete());
        assertEquals(2, llm.calls());
    }

    @Test
    void historyIsWrittenIntoTheTranscript() {
        FakeToolLlm llm = new FakeToolLlm().text("Final Answer: ok");
        agent(llm, 3).run("E Seregno?", List.of(ChatMessage.user("Monza?"), ChatMessage.assistant("-10%")));
        String transcript = llm.requests.get(0).get(1).path("content").asText();
        assertTrue(transcript.startsWith("Conversazione precedente:\nUtente: Monza?\nAssistente: -10%"), transcript);
        assertTrue(transcript.contains("Domanda: E Seregno?"));
    }

    // ----- il parser, con output realistici -----

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', textBlock = """
            azione semplice         | Action: list_stores\\nAction Input: {}                                | list_stores | {}
            spazi e righe vuote     | Thought: x\\n\\nAction:   list_stores  \\n\\nAction Input:   {}      | list_stores | {}
            input su piu righe      | Action: top\\nAction Input: {\\n  "from": "a",\\n  "to": "b"\\n}      | top         | {\\n  "from": "a",\\n  "to": "b"\\n}
            testo prima del thought | Vediamo...\\nThought: ok\\nAction: x_y\\nAction Input: {"a": 1}      | x_y         | {"a": 1}
            """)
    void parsesRealisticActions(String label, String text, String action, String input) {
        ReactAgent.Parsed p = ReactAgent.parse(text.replace("\\n", "\n"));
        assertEquals(action, p.action());
        assertEquals(input.replace("\\n", "\n"), p.input());
        assertNull(p.finalAnswer());
    }

    @Test
    void finalAnswerWinsWhenItComesFirst() {
        ReactAgent.Parsed p = ReactAgent.parse("Thought: ok\nFinal Answer: 42\nAction: list_stores");
        assertEquals("42", p.finalAnswer());
        assertNull(p.action());
    }

    @Test
    void anActionWinsWhenItComesBeforeTheFinalAnswer() {
        ReactAgent.Parsed p = ReactAgent.parse("Action: list_stores\nAction Input: {}\nFinal Answer: inventata");
        assertEquals("list_stores", p.action());
        assertNull(p.finalAnswer());
    }

    @Test
    void textWithoutActionOrAnswerIsNotParsed() {
        ReactAgent.Parsed p = ReactAgent.parse("Penso che dovrei guardare i dati.");
        assertNull(p.action());
        assertNull(p.finalAnswer());
    }

    @Test
    void multiLineFinalAnswersAreKept() {
        assertEquals("riga 1\nriga 2", ReactAgent.parse("Final Answer: riga 1\nriga 2").finalAnswer());
    }
}
