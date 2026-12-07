package io.github.auticad.retail.tools;

import io.github.auticad.retail.agent.AgentDb;
import io.github.auticad.retail.agent.RetailData;
import io.github.auticad.retail.agent.ToolChatClient;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;
import io.github.auticad.retail.assistant.AgentModes;
import io.github.auticad.retail.assistant.AssistantFactory;
import io.github.auticad.retail.assistant.EvalQuestion;
import io.github.auticad.retail.assistant.Evaluation;
import io.github.auticad.retail.assistant.InsightAssistant;
import io.github.auticad.retail.exception.DatabaseException;
import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.rag.OpenAiEmbeddingClient;
import io.github.auticad.retail.rag.PgVectorStore;
import io.github.auticad.retail.rag.RagService;
import io.github.auticad.retail.repository.JdbcAnalyticsRepository;
import io.github.auticad.retail.service.MonthOverMonth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Tappa 30: misura l'assistente completo (router, dati, documenti, verifica) sulle 30 domande di
 * {@code src/test/resources/eval/assistant-questions.csv}, una modalità dell'agente alla volta, e scrive {@code docs/evaluation.md}.
 *
 * Uso: {@code mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.AssistantEvaluation" "-Dexec.args=react json"}
 * (modalità: tools, react, json; senza argomenti react e json). Servono il database con i dati (voce 14 del menu),
 * i documenti già indicizzati (voce 20) e Ollama con il modello di chat e quello di embedding.
 *
 * Il report non dice se il modello è «buono»: dice dove sbaglia, con quale frequenza e con quale incertezza
 * (intervallo di Wilson al 95%). Con 30 domande una differenza di pochi punti non è distinguibile dal caso.
 */
public final class AssistantEvaluation {

    static final Path QUESTIONS = Path.of("src", "test", "resources", "eval", "assistant-questions.csv");
    static final Path OUTPUT = Path.of("docs", "evaluation.md");
    private static final int MAX_STEPS = 8;
    private static final double TEMPERATURE = 0.1;

    private AssistantEvaluation() {
    }

    public static void main(String[] args) throws IOException, DatabaseException {
        List<String> modes = args.length > 0 ? List.of(args) : List.of("react", "json");
        for (String mode : modes) {
            if (!AgentModes.ALL.contains(mode)) {
                throw new IllegalArgumentException("modalità sconosciuta: " + mode + " (usa " + String.join(", ", AgentModes.ALL) + ")");
            }
        }
        List<EvalQuestion> questions = EvalQuestion.load(QUESTIONS);
        Db readOnly = AgentDb.readOnlyFromEnv();
        RetailData data = RetailData.from(new JdbcAnalyticsRepository(readOnly));
        List<MonthOverMonth> months = data.monthOverMonth();
        LocalDate from = months.stream().map(MonthOverMonth::month).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = YearMonth.from(months.stream().map(MonthOverMonth::month).max(Comparator.naturalOrder()).orElseThrow()).atEndOfMonth();

        var embedding = OpenAiEmbeddingClient.fromEnv();
        PgVectorStore store = new PgVectorStore(readOnly, embedding.dimensions());
        if (store.count() == 0) {
            throw new IllegalStateException("nessun documento indicizzato: esegui prima la voce 20 del menu");
        }
        RagService rag = new RagService(embedding, store);
        var toolLlm = ToolChatClient.fromEnv(TEMPERATURE);
        LlmClient jsonLlm = OpenAiCompatibleClient.fromEnv(TEMPERATURE, true);
        LlmClient textLlm = OpenAiCompatibleClient.fromEnv(TEMPERATURE, false);

        List<Evaluation.ModeResult> results = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (String mode : modes) {
            InsightAssistant assistant = AssistantFactory.create(mode, toolLlm, jsonLlm, textLlm, data, rag, today, from, to, MAX_STEPS, null);
            results.add(Evaluation.run(mode, assistant::ask, questions, System.out));
        }
        String report = Evaluation.report(results, today, toolLlm.describe(), embedding.model());
        Files.createDirectories(OUTPUT.getParent());
        Files.writeString(OUTPUT, report, StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("Scritto in " + OUTPUT.toAbsolutePath());
    }
}
