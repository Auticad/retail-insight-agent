package io.github.auticad.retail.assistant;

import io.github.auticad.retail.tools.AgentComparison;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class EvalQuestionTest {

    static final Path FILE = Path.of("src", "test", "resources", "eval", "assistant-questions.csv");

    @Test
    void theSetHasThirtyQuestionsWithUniqueIdsAndTheIntendedMix() throws IOException {
        List<EvalQuestion> all = EvalQuestion.load(FILE);
        assertEquals(30, all.size());
        assertEquals(30, all.stream().map(EvalQuestion::id).distinct().count());
        Map<Route, Long> mix = all.stream().collect(Collectors.groupingBy(EvalQuestion::route, Collectors.counting()));
        assertEquals(12L, mix.get(Route.DATA));
        assertEquals(9L, mix.get(Route.POLICY));
        assertEquals(5L, mix.get(Route.BOTH));
        assertEquals(4L, mix.get(Route.OUT_OF_SCOPE));
        assertEquals(30, all.stream().map(EvalQuestion::question).distinct().count());
    }

    @Test
    void theTenQuestionsOfStep28AreStillInTheSet() throws IOException {
        List<EvalQuestion> all = EvalQuestion.load(FILE);
        for (AgentComparison.Case old : AgentComparison.load(Path.of("src", "test", "resources", "eval", "agent-questions.csv"))) {
            EvalQuestion q = all.stream().filter(e -> e.question().equals(old.question())).findFirst()
                    .orElseThrow(() -> new AssertionError("manca: " + old.question()));
            assertEquals(Route.DATA, q.route());
            assertEquals(List.of(old.accepted()), q.facts(), old.question());
        }
    }

    @Test
    void everyQuestionInScopeNeedsAtLeastOneExpectedFact() throws IOException {
        for (EvalQuestion q : EvalQuestion.load(FILE)) {
            if (q.route() == Route.OUT_OF_SCOPE) {
                assertTrue(q.facts().isEmpty(), q.id());
            } else {
                assertFalse(q.facts().isEmpty(), q.id());
            }
        }
    }

    @Test
    void factsMustAllBePresentAndAlternativesAreInterchangeable() {
        EvalQuestion q = new EvalQuestion("X", Route.BOTH, "?", List.of(List.of("monza"), List.of("area manager", "responsabile di area")));
        assertTrue(q.factsPresent("Monza: serve l'approvazione dell'area manager."));
        assertTrue(q.factsPresent("MONZA, approva il responsabile di area"));
        assertFalse(q.factsPresent("Monza ha perso il 10,56%"), "manca il secondo fatto");
        assertFalse(q.factsPresent("L'area manager approva"), "manca il primo fatto");
    }

    @Test
    void punctuationInNumbersIsIgnored() {
        EvalQuestion q = new EvalQuestion("X", Route.DATA, "?", List.of(List.of("46767")));
        assertTrue(q.factsPresent("Desio ha fatturato 46.767,23 €"));
        assertTrue(q.factsPresent("46767 euro"));
        assertFalse(q.factsPresent("Desio ha fatturato 52.000 €"));
    }

    @Test
    void malformedFilesAreRefusedWithTheLine(@TempDir Path folder) throws IOException {
        Path bad = folder.resolve("bad.csv");
        Files.writeString(bad, "D01;DATA;solo tre campi\n");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> EvalQuestion.load(bad)).getMessage().contains("solo tre campi"));
        Files.writeString(bad, "D01;QUASI;domanda;x\n");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> EvalQuestion.load(bad)).getMessage().contains("QUASI"));
        Files.writeString(bad, "D01;DATA;a;x\nD01;DATA;b;y\n");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> EvalQuestion.load(bad)).getMessage().contains("ripetuto"));
        Files.writeString(bad, "D01;DATA;a;-\n");
        assertThrows(IllegalArgumentException.class, () -> EvalQuestion.load(bad));
    }
}
