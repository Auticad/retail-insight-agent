package io.github.auticad.retail.tools;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.AgentDb;
import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.agent.JsonActionAgent;
import io.github.auticad.retail.agent.Prompts;
import io.github.auticad.retail.agent.ReactAgent;
import io.github.auticad.retail.agent.RetailData;
import io.github.auticad.retail.agent.RetailTools;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolChatClient;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.repository.JdbcAnalyticsRepository;
import io.github.auticad.retail.service.MonthOverMonth;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tappa 28: confronta le modalità dell'agente (tool calling, ReAct, azioni JSON) sulle stesse domande, con lo stesso modello.
 * Un solo caso non dimostra niente: i modelli sbagliano in modo diverso a ogni prova, si guardano le percentuali.
 *
 * Uso: {@code mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.AgentComparison" "-Dexec.args=react json"}
 * (modalità: tools, react, json; senza argomenti react e json, le due che funzionano con ogni modello).
 * Modello, indirizzo e database arrivano dall'ambiente come per il programma; il database deve avere le migrazioni V2 e V3
 * e i dati caricati (voce 14 del menu). Scrive {@code output/agent-comparison.md}.
 */
public final class AgentComparison {

    static final Path CASES = Path.of("src", "test", "resources", "eval", "agent-questions.csv");
    static final Path OUTPUT = Path.of("output", "agent-comparison.md");
    private static final int MAX_STEPS = 8;
    private static final double TEMPERATURE = 0.1;

    private AgentComparison() {
    }

    /** Una domanda con le risposte accettate: basta che la risposta dell'agente ne contenga una. */
    public record Case(String question, List<String> accepted) {
    }

    public static void main(String[] args) throws IOException, DatabaseException {
        List<String> modes = args.length > 0 ? List.of(args) : List.of("react", "json");
        RetailData data = RetailData.from(new JdbcAnalyticsRepository(AgentDb.readOnlyFromEnv()));
        List<MonthOverMonth> months = data.monthOverMonth();
        LocalDate from = months.stream().map(MonthOverMonth::month).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = months.stream().map(MonthOverMonth::month).max(Comparator.naturalOrder()).orElseThrow();
        String prompt = Prompts.dataAnalyst(LocalDate.now(), from, YearMonth.from(to).atEndOfMonth());
        List<Tool> tools = new RetailTools(data).all();

        var toolLlm = ToolChatClient.fromEnv(TEMPERATURE);
        var jsonLlm = OpenAiCompatibleClient.fromEnv(TEMPERATURE, true);
        Map<String, AgentRunner> runners = new LinkedHashMap<>();
        for (String mode : modes) {
            runners.put(mode, switch (mode) {
                case "tools" -> new Agent(toolLlm, tools, prompt, MAX_STEPS, null);
                case "react" -> new ReactAgent(toolLlm, tools, prompt, MAX_STEPS, null);
                case "json" -> new JsonActionAgent(jsonLlm, tools, prompt, MAX_STEPS, null);
                default -> throw new IllegalArgumentException("modalità sconosciuta: " + mode + " (usa tools, react, json)");
            });
        }
        String report = compare(runners, load(CASES), LocalDate.now(), toolLlm.describe(), System.out);
        Files.createDirectories(OUTPUT.getParent());
        Files.writeString(OUTPUT, report, StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("Scritto in " + OUTPUT.toAbsolutePath());
    }

    /** Righe «domanda;risposta|risposta»; vuote e commenti (#) ignorati. */
    public static List<Case> load(Path file) throws IOException {
        List<Case> cases = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int i = line.lastIndexOf(';');
            if (i < 1 || i == line.length() - 1) {
                throw new IllegalArgumentException("riga non valida in " + file + " (serve «domanda;risposte»): " + line);
            }
            cases.add(new Case(line.substring(0, i).strip(), List.of(line.substring(i + 1).strip().split("\\|"))));
        }
        return cases;
    }

    /**
     * Vero se la risposta contiene una delle risposte accettate. Punti e virgole sono tolti da entrambe le parti,
     * così «46.767,23 €» contiene «46767». Il controllo è grossolano (non verifica che il numero sia attribuito alla
     * cosa giusta): serve a confrontare le modalità tra loro, non a certificare una risposta.
     */
    public static boolean isCorrect(String answer, Case c) {
        String a = normalise(answer);
        return c.accepted().stream().map(AgentComparison::normalise).anyMatch(a::contains);
    }

    private static String normalise(String s) {
        return s.toLowerCase(Locale.ITALY).replace(".", "").replace(",", "");
    }

    /** Esegue ogni domanda con ogni modalità e restituisce la tabella in Markdown. */
    public static String compare(Map<String, AgentRunner> runners, List<Case> cases, LocalDate day, String model, PrintStream progress) {
        if (cases.isEmpty() || runners.isEmpty()) {
            throw new IllegalArgumentException("servono almeno una domanda e una modalità");
        }
        StringBuilder out = new StringBuilder();
        out.append("# Confronto tra le modalità dell'agente\n\n")
                .append("Data: ").append(day).append(" · modello: ").append(model).append(" · ")
                .append(cases.size()).append(" domande, una ripetizione\n\n")
                .append("| Modalità | Corrette | Incomplete | Chiamate al modello (media) | Strumenti (media) | Token in/out (totale) | Tempo medio |\n")
                .append("|---|---|---|---|---|---|---|\n");
        StringBuilder wrong = new StringBuilder();
        for (var entry : runners.entrySet()) {
            int correct = 0;
            int incomplete = 0;
            long calls = 0;
            long toolCalls = 0;
            long in = 0;
            long outTokens = 0;
            long millis = 0;
            for (Case c : cases) {
                long start = System.nanoTime();
                AgentResult r;
                try {
                    r = entry.getValue().run(c.question());
                } catch (RuntimeException e) {
                    // un errore del modello su una domanda non deve cancellare le altre misure
                    r = new AgentResult("(errore: " + e.getMessage() + ")", List.of(), 0, 0, 0, false);
                }
                millis += (System.nanoTime() - start) / 1_000_000;
                calls += r.modelCalls();
                toolCalls += r.toolCalls();
                in += r.inputTokens();
                outTokens += r.outputTokens();
                boolean ok = r.complete() && isCorrect(r.answer(), c);
                if (ok) {
                    correct++;
                } else {
                    wrong.append("- **").append(entry.getKey()).append("** · ").append(c.question()).append(" → ")
                            .append(r.answer().replace('\n', ' ')).append('\n');
                }
                if (!r.complete()) {
                    incomplete++;
                }
                if (progress != null) {
                    progress.println(entry.getKey() + " · " + (ok ? "ok      " : "SBAGLIATA") + " · " + c.question());
                }
            }
            int n = cases.size();
            out.append(String.format(Locale.ITALY, "| %s | %d/%d | %d | %.1f | %.1f | %,d / %,d | %.1f s |%n",
                    entry.getKey(), correct, n, incomplete, (double) calls / n, (double) toolCalls / n, in, outTokens,
                    millis / 1000.0 / n));
        }
        if (wrong.length() > 0) {
            out.append("\n## Risposte non corrette o incomplete\n\n").append(wrong);
        }
        return out.toString();
    }
}
