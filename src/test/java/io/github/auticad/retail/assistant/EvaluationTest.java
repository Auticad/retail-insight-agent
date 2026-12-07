package io.github.auticad.retail.assistant;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class EvaluationTest {

    private static Answer answer(String text, Route route, boolean complete, List<String> unsupported) {
        return new Answer(text, route, false, List.of(), List.of(), unsupported, 0, 3, 1, 300, 60, complete);
    }

    private static final List<EvalQuestion> QUESTIONS = List.of(
            new EvalQuestion("D01", Route.DATA, "Quanto ha fatturato Desio?", List.of(List.of("46767"))),
            new EvalQuestion("P01", Route.POLICY, "Entro quanti giorni si rende?", List.of(List.of("30 giorni"))),
            new EvalQuestion("B01", Route.BOTH, "Dati e regola?", List.of(List.of("monza"), List.of("area manager"))),
            new EvalQuestion("O01", Route.OUT_OF_SCOPE, "Che tempo fa?", List.of()));

    private final PrintStream quiet = new PrintStream(new ByteArrayOutputStream());

    @Test
    void eachWayToFailHasItsOwnLabel() {
        Map<String, Answer> script = Map.of(
                "Quanto ha fatturato Desio?", answer("Desio ha fatturato 46.767,23 €", Route.DATA, true, List.of()),
                "Entro quanti giorni si rende?", answer("Entro 14 giorni", Route.POLICY, true, List.of()),
                "Dati e regola?", answer("Monza, area manager", Route.BOTH, false, List.of()),
                "Che tempo fa?", answer("Domani sole", Route.DATA, true, List.of()));
        Evaluation.ModeResult r = Evaluation.run("react", script::get, QUESTIONS, quiet);
        assertEquals(List.of(true, false, false, false), r.outcomes().stream().map(EvalOutcome::passed).toList());
        assertEquals(EvalOutcome.Failure.FATTO_MANCANTE, r.outcomes().get(1).failure());
        assertEquals(EvalOutcome.Failure.INCOMPLETA, r.outcomes().get(2).failure());
        assertEquals(EvalOutcome.Failure.ROTTA_SBAGLIATA, r.outcomes().get(3).failure());
        assertEquals(1, r.passed());
    }

    @Test
    void anUnverifiedNumberFailsEvenIfTheFactIsThere() {
        Answer a = answer("Desio ha fatturato 46.767,23 € e il 9% in più", Route.DATA, true, List.of("9"));
        EvalOutcome o = EvalOutcome.of(QUESTIONS.get(0), a, 10);
        assertEquals(EvalOutcome.Failure.NUMERO_NON_VERIFICATO, o.failure());
    }

    @Test
    void aWrongRouteWithTheRightAnswerStillPassesButIsCountedApart() {
        Answer a = answer("Desio ha fatturato 46.767,23 €", Route.BOTH, true, List.of());
        EvalOutcome o = EvalOutcome.of(QUESTIONS.get(0), a, 10);
        assertTrue(o.passed());
        assertFalse(o.routeOk());
    }

    @Test
    void aWrongRouteWithAMissingFactIsBlamedOnTheRoute() {
        Answer a = answer("Non lo so", Route.POLICY, true, List.of());
        assertEquals(EvalOutcome.Failure.ROTTA_SBAGLIATA, EvalOutcome.of(QUESTIONS.get(0), a, 10).failure());
    }

    @Test
    void anOutOfScopeQuestionIsPassedByNotAnswering() {
        Answer a = answer(InsightAssistant.OUT_OF_SCOPE_TEXT, Route.OUT_OF_SCOPE, true, List.of());
        assertTrue(EvalOutcome.of(QUESTIONS.get(3), a, 10).passed());
    }

    @Test
    void anExceptionOnOneQuestionDoesNotStopTheOthers() {
        Function<String, Answer> flaky = q -> {
            if (q.startsWith("Entro")) {
                throw new IllegalStateException("modello spento");
            }
            return answer("Desio ha fatturato 46.767,23 €, Monza, area manager, 30 giorni", Route.DATA, true, List.of());
        };
        Evaluation.ModeResult r = Evaluation.run("json", flaky, QUESTIONS, quiet);
        assertEquals(4, r.outcomes().size());
        assertEquals(EvalOutcome.Failure.ERRORE, r.outcomes().get(1).failure());
        assertEquals("modello spento", r.outcomes().get(1).error());
    }

    @Test
    void theMostFrequentFailureIsReportedPerMode() {
        Function<String, Answer> alwaysWrong = q -> answer("boh", Route.DATA, true, List.of());
        Evaluation.ModeResult r = Evaluation.run("react", alwaysWrong, QUESTIONS, quiet);
        var top = r.mostFrequentFailure().orElseThrow();
        assertEquals(EvalOutcome.Failure.ROTTA_SBAGLIATA, top.getKey(), "tre domande con la rotta diversa da DATA");
        assertEquals(3L, top.getValue());
        Evaluation.ModeResult perfect = Evaluation.run("tools", q -> answer(
                q.contains("Desio") ? "46767" : q.contains("Entro") ? "30 giorni" : q.contains("Dati") ? "monza area manager" : "-",
                q.contains("Desio") ? Route.DATA : q.contains("Entro") ? Route.POLICY : q.contains("Dati") ? Route.BOTH : Route.OUT_OF_SCOPE,
                true, List.of()), QUESTIONS, quiet);
        assertEquals(4, perfect.passed());
        assertTrue(perfect.mostFrequentFailure().isEmpty());
    }

    @Test
    void theReportShowsPassedWithIntervalFailuresAndTheOverlapWarning() {
        Evaluation.ModeResult a = Evaluation.run("react", q -> answer("46767 30 giorni monza area manager", Route.BOTH, true, List.of()), QUESTIONS, quiet);
        Evaluation.ModeResult b = Evaluation.run("json", q -> answer("46767", Route.DATA, true, List.of("5")), QUESTIONS, quiet);
        String report = Evaluation.report(List.of(a, b), LocalDate.of(2026, 12, 7), "gemma3:1b", "nomic-embed-text");
        assertTrue(report.contains("# Valutazione dell'assistente"));
        assertTrue(report.contains("gemma3:1b") && report.contains("nomic-embed-text"));
        assertTrue(report.contains("| react | 3/4 |"), report);
        assertTrue(report.contains("Intervallo 95%"));
        assertTrue(report.contains("non sono distinguibili"));
        assertTrue(report.contains("## Per tipo di domanda"));
        assertTrue(report.contains("## Domande non superate"));
        assertTrue(report.contains("numeri non spiegati: 5"));
        assertTrue(report.contains("| DATA |") && report.contains("| OUT_OF_SCOPE |"));
    }

    @Test
    void aReportNeedsAtLeastOneQuestionAndOneMode() {
        assertThrows(IllegalArgumentException.class, () -> Evaluation.report(List.of(), LocalDate.now(), "m", "e"));
        assertThrows(IllegalArgumentException.class, () -> Evaluation.report(
                List.of(new Evaluation.ModeResult("x", List.of())), LocalDate.now(), "m", "e"));
    }
}
