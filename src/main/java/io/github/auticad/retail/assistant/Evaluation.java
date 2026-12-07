package io.github.auticad.retail.assistant;

import java.io.PrintStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Esegue l'insieme di domande con una o più configurazioni dell'assistente e scrive il rapporto in Markdown. */
public final class Evaluation {

    private Evaluation() {
    }

    /** Tutte le risposte di una configurazione (per esempio «react»). */
    public record ModeResult(String label, List<EvalOutcome> outcomes) {

        public ModeResult {
            outcomes = List.copyOf(outcomes);
        }

        public int passed() {
            return (int) outcomes.stream().filter(EvalOutcome::passed).count();
        }

        public int routeCorrect() {
            return (int) outcomes.stream().filter(EvalOutcome::routeOk).count();
        }

        /** Il motivo di fallimento più frequente, con quante volte; vuoto se non ha fallito nessuna domanda. */
        public Optional<Map.Entry<EvalOutcome.Failure, Long>> mostFrequentFailure() {
            return outcomes.stream().filter(o -> !o.passed())
                    .collect(java.util.stream.Collectors.groupingBy(EvalOutcome::failure, () -> new EnumMap<>(EvalOutcome.Failure.class),
                            java.util.stream.Collectors.counting()))
                    .entrySet().stream().max(Map.Entry.<EvalOutcome.Failure, Long>comparingByValue()
                            .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())));
        }
    }

    /** Fa girare l'assistente su tutte le domande; un errore su una domanda non cancella le altre misure. */
    public static ModeResult run(String label, Function<String, Answer> assistant, List<EvalQuestion> questions, PrintStream progress) {
        List<EvalOutcome> outcomes = new ArrayList<>();
        for (EvalQuestion q : questions) {
            long start = System.nanoTime();
            EvalOutcome outcome;
            try {
                Answer a = assistant.apply(q.question());
                outcome = EvalOutcome.of(q, a, (System.nanoTime() - start) / 1_000_000);
            } catch (RuntimeException e) {
                outcome = EvalOutcome.error(q, e, (System.nanoTime() - start) / 1_000_000);
            }
            outcomes.add(outcome);
            if (progress != null) {
                progress.println(label + " · " + q.id() + " · " + (outcome.passed() ? "ok       " : "NON SUPERATA")
                        + (outcome.passed() ? "" : " (" + outcome.failure().label() + ")") + " · " + q.question());
            }
        }
        return new ModeResult(label, outcomes);
    }

    public static String report(List<ModeResult> results, LocalDate day, String model, String embeddingModel) {
        if (results.isEmpty() || results.get(0).outcomes().isEmpty()) {
            throw new IllegalArgumentException("servono almeno una configurazione e una domanda");
        }
        int n = results.get(0).outcomes().size();
        StringBuilder out = new StringBuilder();
        out.append("# Valutazione dell'assistente\n\n")
                .append("Data: ").append(day).append(" · modello: ").append(model).append(" · embedding: ").append(embeddingModel)
                .append(" · ").append(n).append(" domande, una ripetizione\n\n")
                .append("Una domanda è superata se la risposta contiene i fatti attesi, non cita numeri che gli strumenti non hanno restituito ")
                .append("e l'agente è arrivato in fondo; la rotta scelta dal router si misura a parte.\n\n")
                .append("| Modalità | Superate | Intervallo 95% | Rotta giusta | Chiamate (media) | Strumenti (media) | Token in/out | Tempo medio | Guasto più frequente |\n")
                .append("|---|---|---|---|---|---|---|---|---|\n");
        for (ModeResult r : results) {
            double[] ci = Stats.wilson(r.passed(), n);
            long calls = 0;
            long tools = 0;
            long in = 0;
            long outTokens = 0;
            long millis = 0;
            for (EvalOutcome o : r.outcomes()) {
                millis += o.millis();
                if (o.answer() != null) {
                    calls += o.answer().modelCalls();
                    tools += o.answer().toolCalls();
                    in += o.answer().inputTokens();
                    outTokens += o.answer().outputTokens();
                }
            }
            String top = r.mostFrequentFailure().map(e -> e.getKey().label() + " (" + e.getValue() + ")").orElse("nessuno");
            out.append(String.format(Locale.ITALY, "| %s | %d/%d | %.0f%%–%.0f%% | %d/%d | %.1f | %.1f | %,d / %,d | %.1f s | %s |%n",
                    r.label(), r.passed(), n, ci[0] * 100, ci[1] * 100, r.routeCorrect(), n,
                    (double) calls / n, (double) tools / n, in, outTokens, millis / 1000.0 / n, top));
        }
        out.append("\nDue modalità con intervalli che si sovrappongono non sono distinguibili con queste domande: ")
                .append("la differenza osservata può essere solo fortuna.\n");

        out.append("\n## Per tipo di domanda\n\n| Rotta attesa |");
        for (ModeResult r : results) {
            out.append(' ').append(r.label()).append(" |");
        }
        out.append("\n|---|").append("---|".repeat(results.size())).append('\n');
        for (Route route : Route.values()) {
            long total = results.get(0).outcomes().stream().filter(o -> o.question().route() == route).count();
            if (total == 0) {
                continue;
            }
            out.append("| ").append(route).append(" |");
            for (ModeResult r : results) {
                long ok = r.outcomes().stream().filter(o -> o.question().route() == route && o.passed()).count();
                out.append(' ').append(ok).append('/').append(total).append(" |");
            }
            out.append('\n');
        }

        StringBuilder failed = new StringBuilder();
        for (ModeResult r : results) {
            for (EvalOutcome o : r.outcomes()) {
                if (!o.passed()) {
                    String text = o.answer() == null ? "(errore: " + o.error() + ")" : o.answer().text();
                    failed.append("- **").append(r.label()).append("** · ").append(o.question().id()).append(" · ")
                            .append(o.failure().label()).append(" · ").append(o.question().question()).append(" → ")
                            .append(shorten(text.replace('\n', ' '), 220));
                    if (o.answer() != null && !o.answer().unsupportedNumbers().isEmpty()) {
                        failed.append(" [numeri non spiegati: ").append(String.join(", ", o.answer().unsupportedNumbers())).append(']');
                    }
                    failed.append('\n');
                }
            }
        }
        if (failed.length() > 0) {
            out.append("\n## Domande non superate\n\n").append(failed);
        }
        return out.toString();
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
