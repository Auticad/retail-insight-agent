package io.github.auticad.retail.assistant;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.auticad.retail.agent.Tool;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceTest {

    private static Tool tool(String name, Object result) {
        return Tool.of(name, "descrizione", JsonNodeFactory.instance.objectNode(), args -> result);
    }

    @Test
    void recordsNumbersOfToolResultsAndPassesTheResultThrough() throws Exception {
        Evidence evidence = new Evidence();
        Tool wrapped = evidence.wrap(List.of(tool("t", List.of(Map.of("revenue", 78659.48, "change_pct", -10.56, "rank", 1))))).get(0);
        assertEquals(List.of(Map.of("revenue", 78659.48, "change_pct", -10.56, "rank", 1)), wrapped.execute(JsonNodeFactory.instance.objectNode()));
        assertTrue(evidence.numbers().containsAll(List.of(78659.48, 10.56, 1.0)), "il segno è ignorato: «in calo del 10,56%»");
        assertEquals(1, evidence.results().size());
    }

    @Test
    void readsItalianNumbersInsideDocumentText() throws Exception {
        Evidence evidence = new Evidence();
        Tool wrapped = evidence.wrap(List.of(tool("d", Map.of("results", List.of(
                Map.of("source", "policy-resi.md", "text", "Rimborso entro 5 giorni, buono da 1.000 euro, sconto del 10,5%")))))).get(0);
        wrapped.execute(JsonNodeFactory.instance.objectNode());
        assertTrue(evidence.numbers().containsAll(List.of(5.0, 1000.0, 10.5)));
        assertEquals(List.of("policy-resi.md"), evidence.sources());
    }

    @Test
    void theSimilarityScoreOfASearchIsNotACompanyFigure() throws Exception {
        Evidence evidence = new Evidence();
        evidence.wrap(List.of(tool("d", Map.of("results", List.of(Map.of("source", "policy-resi.md", "score", 0.28,
                "text", "Entro 30 giorni.")))))).get(0).execute(JsonNodeFactory.instance.objectNode());
        assertTrue(evidence.numbers().contains(30.0));
        assertFalse(evidence.numbers().contains(0.28), "una risposta che scrive 0,28 non è spiegata dai documenti");
        assertEquals(List.of("policy-resi.md"), evidence.sources());
    }

    @Test
    void numbersInTheQuestionAreAllowed() {
        Evidence evidence = new Evidence();
        evidence.addQuestion("Può il responsabile fare uno sconto del 25%?");
        assertTrue(evidence.numbers().contains(25.0));
    }

    @Test
    void clearForgetsEverything() throws Exception {
        Evidence evidence = new Evidence();
        evidence.wrap(List.of(tool("t", Map.of("source", "a.md", "n", 42)))).get(0).execute(JsonNodeFactory.instance.objectNode());
        evidence.addQuestion("domanda 7");
        evidence.clear();
        assertTrue(evidence.numbers().isEmpty());
        assertTrue(evidence.sources().isEmpty());
        assertTrue(evidence.results().isEmpty());
    }

    @Test
    void aFailingToolRecordsNothingAndKeepsItsException() {
        Evidence evidence = new Evidence();
        Tool failing = Tool.of("t", "d", JsonNodeFactory.instance.objectNode(), args -> {
            throw new IllegalArgumentException("argomento non valido");
        });
        Tool wrapped = evidence.wrap(List.of(failing)).get(0);
        assertThrows(IllegalArgumentException.class, () -> wrapped.execute(JsonNodeFactory.instance.objectNode()));
        assertTrue(evidence.results().isEmpty());
    }
}
