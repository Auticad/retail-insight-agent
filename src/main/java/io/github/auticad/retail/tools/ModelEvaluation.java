package io.github.auticad.retail.tools;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.EvalCases;
import io.github.auticad.retail.ai.EvalHarness;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;
import io.github.auticad.retail.exception.DataImportException;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Tappa 27m: misura uno o più modelli sui casi di {@code src/test/resources/eval/reviews.jsonl}
 * e scrive la tabella da riportare in {@code docs/model-choice.md}.
 *
 * Uso: argomenti = nomi dei modelli (per esempio {@code llama3.1:8b llama3.2:3b}); senza argomenti usa LLM_MODEL.
 * Indirizzo e chiave arrivano da LLM_BASE_URL e LLM_API_KEY; EVAL_REPETITIONS cambia le ripetizioni (predefinite 3).
 */
public final class ModelEvaluation {

    static final Path CASES = Path.of("src", "test", "resources", "eval", "reviews.jsonl");
    static final Path OUTPUT = Path.of("output", "model-eval.md");
    static final double TEMPERATURE = 0.2;
    private static final int DEFAULT_REPETITIONS = 3;

    private ModelEvaluation() {
    }

    public static void main(String[] args) throws DataImportException, IOException {
        List<String> models = args.length > 0 ? List.of(args)
                : List.of(valueOrDefault(System.getenv("LLM_MODEL"), OpenAiCompatibleClient.DEFAULT_MODEL));
        int repetitions = Integer.parseInt(valueOrDefault(System.getenv("EVAL_REPETITIONS"), "" + DEFAULT_REPETITIONS));
        Function<String, LlmClient> factory = model -> OpenAiCompatibleClient.fromEnv(
                key -> key.equals("LLM_MODEL") ? model : System.getenv(key), TEMPERATURE, true);

        String report = evaluate(factory, models, EvalCases.load(CASES), repetitions, LocalDate.now(), System.out);
        Files.createDirectories(OUTPUT.getParent());
        Files.writeString(OUTPUT, report, StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("Scritto in " + OUTPUT.toAbsolutePath());
    }

    static String evaluate(Function<String, LlmClient> factory, List<String> models, List<EvalCases.Item> items,
                           int repetitions, LocalDate day, PrintStream progress) {
        if (repetitions < 1 || items.isEmpty()) {
            throw new IllegalArgumentException("servono almeno un caso e una ripetizione");
        }
        List<EvalHarness.Case> cases = items.stream().map(EvalCases.Item::toCase).toList();
        TreeSet<String> types = new TreeSet<>();
        items.forEach(i -> types.add(i.tipo()));

        StringBuilder summary = new StringBuilder("| Modello | Accuratezza media | Min-max tra ripetizioni | Latenza p50 (ms) "
                + "| Latenza p95 (ms) | Token in (medi) | Token out (medi) | Chiamate fallite |\n|---|---:|---:|---:|---:|---:|---:|---:|\n");
        StringBuilder byType = new StringBuilder("| Modello | " + String.join(" | ", types) + " |\n|---|"
                + "---:|".repeat(types.size()) + "\n");
        StringBuilder errors = new StringBuilder();
        List<String> descriptions = new ArrayList<>();

        for (String model : models) {
            LlmClient llm = factory.apply(model);
            descriptions.add(llm.describe());
            progress.println("Modello " + model + ": caricamento (la prima chiamata può richiedere un minuto)...");
            try {
                // chiamata a vuoto, fuori dalle misure: il caricamento in memoria falserebbe il 95° percentile
                llm.chat(List.of(ChatMessage.user("Rispondi con l'oggetto JSON {}")));
            } catch (LlmException e) {
                progress.println("  non utilizzabile: " + e.getMessage());
                summary.append("| ").append(model).append(" | non misurato | | | | | | |\n");
                errors.append("- ").append(model).append(": ").append(e.getMessage()).append('\n');
                continue;
            }
            List<EvalHarness.Result> all = new ArrayList<>();
            double min = 1;
            double max = 0;
            for (int rep = 1; rep <= repetitions; rep++) {
                List<EvalHarness.Result> results = EvalHarness.run(llm, cases);
                double accuracy = EvalHarness.summarize(model, results).accuracy();
                min = Math.min(min, accuracy);
                max = Math.max(max, accuracy);
                all.addAll(results);
                progress.printf(Locale.ITALY, "  ripetizione %d/%d: accuratezza %.0f%%%n", rep, repetitions, accuracy * 100);
            }
            EvalHarness.Summary s = EvalHarness.summarize(model, all);
            summary.append(String.format(Locale.ITALY, "| %s | %.1f%% | %.0f%%-%.0f%% | %d | %d | %.0f | %.0f | %d |%n",
                    model, s.accuracy() * 100, min * 100, max * 100, s.p50ms(), s.p95ms(), s.avgInTok(), s.avgOutTok(),
                    s.errors()));

            byType.append("| ").append(model);
            for (String type : types) {
                long total = 0;
                long ok = 0;
                for (int i = 0; i < all.size(); i++) {
                    if (items.get(i % items.size()).tipo().equals(type)) {
                        total++;
                        ok += all.get(i).ok() ? 1 : 0;
                    }
                }
                byType.append(" | ").append(ok).append('/').append(total);
            }
            byType.append(" |\n");

            Map<String, String> wrong = new LinkedHashMap<>();
            all.stream().filter(r -> !r.ok()).forEach(r -> wrong.putIfAbsent(r.id(), r.output().replace('\n', ' ')));
            wrong.forEach((id, out) -> errors.append("- ").append(model).append(' ').append(id).append(": `")
                    .append(out.length() > 160 ? out.substring(0, 160) + "..." : out).append("`\n"));
        }

        return "# Risultati della valutazione\n\n"
                + "Data: " + day + ". Casi: " + items.size() + ". Ripetizioni: " + repetitions
                + ". Temperatura: " + TEMPERATURE + ". JSON mode attivo.\n"
                + "Servizio: " + String.join("; ", descriptions) + ".\n"
                + "Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name") + ", "
                + Runtime.getRuntime().availableProcessors() + " processori logici. "
                + "RAM, GPU e versione di Ollama vanno annotate a mano.\n\n"
                + "## Sintesi\n\n" + summary + "\n## Risposte corrette per tipo di caso\n\n" + byType
                + "\n## Casi sbagliati (prima risposta errata per caso)\n\n" + (errors.isEmpty() ? "Nessuno.\n" : errors);
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
