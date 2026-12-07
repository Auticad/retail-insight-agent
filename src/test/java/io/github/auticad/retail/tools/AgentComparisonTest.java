package io.github.auticad.retail.tools;

import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.tools.AgentComparison.Case;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgentComparisonTest {

    private static AgentResult result(String answer, boolean complete) {
        return new AgentResult(answer, List.of(), 2, 100, 10, complete);
    }

    @Test
    void theShippedCasesAreWellFormed() throws IOException {
        List<Case> cases = AgentComparison.load(AgentComparison.CASES);
        assertEquals(10, cases.size());
        assertTrue(cases.stream().allMatch(c -> c.question().endsWith("?") && !c.accepted().isEmpty()));
        assertEquals(List.of("seconda", "secondo", "2°", "posto 2"), cases.get(8).accepted());
    }

    @Test
    void separatorsAreIgnoredWhenCheckingNumbers() {
        Case c = new Case("q", List.of("46767"));
        assertTrue(AgentComparison.isCorrect("Desio ha fatturato 46.767,23 €.", c));
        assertTrue(AgentComparison.isCorrect("Desio: 46767 euro", c));
        assertFalse(AgentComparison.isCorrect("Desio ha fatturato 52.000 €.", c));
    }

    @Test
    void textIsComparedWithoutCase() {
        assertTrue(AgentComparison.isCorrect("La CATEGORIA è Accessori", new Case("q", List.of("accessori"))));
    }

    @Test
    void anAlternativeIsEnough() {
        Case c = new Case("q", List.of("seconda", "secondo"));
        assertTrue(AgentComparison.isCorrect("È al secondo posto", c));
    }

    @Test
    void aBadLineIsRejected(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws IOException {
        java.nio.file.Path f = java.nio.file.Files.writeString(dir.resolve("c.csv"), "domanda senza risposta\n");
        assertThrows(IllegalArgumentException.class, () -> AgentComparison.load(f));
    }

    @Test
    void theReportCountsCorrectIncompleteAndFailedRuns() {
        List<Case> cases = List.of(new Case("Quanto ha perso Monza?", List.of("1056")),
                new Case("Categoria migliore?", List.of("accessori")),
                new Case("Terza", List.of("x")));
        AgentRunner good = (q, h) -> result(q.startsWith("Quanto") ? "Il 10,56%" : "accessori", true);
        AgentRunner flaky = (q, h) -> {
            if (q.startsWith("Quanto")) {
                return result("Il 10,56%", true);
            }
            if (q.startsWith("Categoria")) {
                return result("Non sono riuscito", false);
            }
            throw new io.github.auticad.retail.ai.LlmException("HTTP 500", 500, null);
        };
        Map<String, AgentRunner> runners = new LinkedHashMap<>();
        runners.put("react", good);
        runners.put("json", flaky);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        String report = AgentComparison.compare(runners, cases, LocalDate.of(2026, 12, 7), "gemma3:1b", new PrintStream(buffer));

        assertTrue(report.contains("modello: gemma3:1b · 3 domande"), report);
        assertTrue(report.matches("(?s).*\\| react \\| 2/3 \\| 0 \\|.*"), report);
        assertTrue(report.matches("(?s).*\\| json \\| 1/3 \\| 2 \\|.*"), report);
        assertTrue(report.contains("Risposte non corrette o incomplete"), report);
        assertTrue(report.contains("(errore: HTTP 500)"), report);
        assertTrue(buffer.toString().contains("react · ok"), buffer.toString());
        assertTrue(buffer.toString().contains("json · SBAGLIATA · Terza"), buffer.toString());
    }

    @Test
    void emptyInputsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> AgentComparison.compare(Map.of(), List.of(new Case("q", List.of("a"))), LocalDate.now(), "m", null));
        assertThrows(IllegalArgumentException.class, () -> AgentComparison.compare(Map.of("a", (AgentRunner) (q, h) -> result("x", true)), List.of(), LocalDate.now(), "m", null));
    }
}
