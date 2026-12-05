package io.github.auticad.retail.tools;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.EvalCases;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.LlmException;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class ModelEvaluationTest {

    private static final PrintStream SILENT = new PrintStream(OutputStream.nullOutputStream());

    /** Un modello che risponde sempre «taglie, negativo»: giusto per un caso, sbagliato per l'altro. */
    private static final LlmClient CONSTANT = messages -> new LlmClient.Reply(
            "{\"categoria\":\"taglie\",\"sentiment\":\"negativo\",\"motivo\":\"m\"}", "stop", 200, 30, 120);

    private static List<EvalCases.Item> items() {
        return List.of(new EvalCases.Item("a", "normale", "x", List.of("taglie"), List.of("negativo")),
                new EvalCases.Item("b", "injection", "y", List.of("prezzo"), List.of("negativo")));
    }

    @Test
    void writesTheTablesForEveryModel() {
        Function<String, LlmClient> factory = model -> model.equals("rotto")
                ? (List<ChatMessage> m) -> {
                    throw new LlmException("HTTP 404 - modello inesistente", 404, null);
                }
                : CONSTANT;
        String report = ModelEvaluation.evaluate(factory, List.of("costante", "rotto"), items(), 3,
                LocalDate.of(2026, 12, 5), SILENT);
        assertTrue(report.contains("| costante | 50,0% | 50%-50% | 120 | 120 | 200 | 30 | 0 |"), report);
        assertTrue(report.contains("| Modello | injection | normale |"), report);
        assertTrue(report.contains("| costante | 0/3 | 3/3 |"), report);
        assertTrue(report.contains("| rotto | non misurato |"), report);
        assertTrue(report.contains("- costante b:"), report);
    }

    @Test
    void needsAtLeastOneRepetition() {
        assertThrows(IllegalArgumentException.class, () -> ModelEvaluation.evaluate(m -> CONSTANT, List.of("m"),
                items(), 0, LocalDate.of(2026, 12, 5), SILENT));
    }
}
