package io.github.auticad.retail.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Esegue un insieme di casi su un LlmClient e riporta accuratezza, latenza e token. */
public final class EvalHarness {

    public record Case(String id, String system, String input, Predicate<String> isCorrect) {
    }

    /** error è true se il servizio non ha risposto: il caso conta come errato ma non entra nei tempi. */
    public record Result(String id, boolean ok, boolean error, long millis, int inTok, int outTok, String output) {
    }

    public record Summary(String model, int n, int errors, double accuracy, long p50ms, long p95ms,
                          double avgInTok, double avgOutTok) {
    }

    private EvalHarness() {
    }

    public static List<Result> run(LlmClient llm, List<Case> cases) {
        List<Result> out = new ArrayList<>();
        for (Case c : cases) {
            try {
                LlmClient.Reply r = llm.chat(List.of(ChatMessage.system(c.system()), ChatMessage.user(c.input())));
                boolean ok = !r.truncated() && c.isCorrect().test(r.text());
                out.add(new Result(c.id(), ok, false, r.millis(), r.inputTokens(), r.outputTokens(), r.text()));
            } catch (LlmException e) {
                out.add(new Result(c.id(), false, true, 0, 0, 0, "ERRORE: " + e.getMessage()));
            }
        }
        return out;
    }

    public static Summary summarize(String model, List<Result> results) {
        List<Result> answered = results.stream().filter(r -> !r.error()).toList();
        // gli errori hanno durata zero: nei percentili farebbero sembrare veloce un modello che non risponde
        List<Long> times = answered.stream().map(Result::millis).sorted().toList();
        double accuracy = results.isEmpty() ? 0 : results.stream().filter(Result::ok).count() / (double) results.size();
        return new Summary(model, results.size(), results.size() - answered.size(), accuracy,
                percentile(times, 50), percentile(times, 95),
                answered.stream().mapToInt(Result::inTok).average().orElse(0),
                answered.stream().mapToInt(Result::outTok).average().orElse(0));
    }

    /** Percentile con il metodo del rango più vicino. */
    static long percentile(List<Long> sorted, int p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }
}
