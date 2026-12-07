package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.ModelJson;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Il primo ciclo agentico, il più semplice: il modello risponde SEMPRE con un oggetto JSON che dice quale azione compiere
 * ({@code {"action": "nome_strumento", "input": {...}}}) oppure che ha finito ({@code {"action": "final", "answer": "..."}}).
 * Il programma esegue l'azione e rimanda il risultato come messaggio, finché arriva «final» o si esaurisce il numero di passi.
 *
 * Funziona con qualunque modello che sappia scrivere JSON, anche piccolo e senza tool calling: è il modo di provare la
 * logica dell'agente con gemma3:1b. Usa il client «semplice» ({@link LlmClient}), con il formato JSON attivo.
 */
public final class JsonActionAgent implements AgentRunner {

    private final LlmClient llm;
    private final ToolBox toolBox;
    private final int maxSteps;
    private final Consumer<AgentStep> tracer;
    private final String intro;

    public JsonActionAgent(LlmClient llm, List<Tool> tools, String domainPrompt, int maxSteps, Consumer<AgentStep> tracer) {
        this.llm = Objects.requireNonNull(llm, "modello obbligatorio");
        this.toolBox = new ToolBox(tools);
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps deve essere almeno 1: " + maxSteps);
        }
        this.maxSteps = maxSteps;
        this.tracer = tracer;
        this.intro = Objects.requireNonNull(domainPrompt, "prompt obbligatorio");
    }

    String systemPrompt() {
        String docs = toolBox.tools().stream()
                .map(t -> "- " + t.name() + ": " + t.description() + " Parametri: " + t.parameters().path("properties"))
                .collect(Collectors.joining("\n"));
        return intro + """


                Per rispondere usi degli strumenti. A OGNI passo scrivi soltanto un oggetto JSON, senza altro testo.
                Per usare uno strumento: {"action": "nome_dello_strumento", "input": {"parametro": "valore"}}
                Quando hai tutti i dati: {"action": "final", "answer": "la risposta per l'utente"}
                Dopo ogni azione riceverai il risultato in un messaggio che inizia con "Risultato".
                Strumenti disponibili:
                """ + docs;
    }

    @Override
    public AgentResult run(String question, List<ChatMessage> history) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(systemPrompt()));
        messages.addAll(history);
        messages.add(ChatMessage.user(question));

        Trace steps = new Trace(tracer);
        int inTokens = 0;
        int outTokens = 0;
        for (int step = 1; step <= maxSteps; step++) {
            LlmClient.Reply reply = llm.chat(messages);
            inTokens += reply.inputTokens();
            outTokens += reply.outputTokens();
            steps.add(step, "modello", "", Trace.abbreviate(reply.text()));
            messages.add(ChatMessage.assistant(reply.text().isBlank() ? "(vuoto)" : reply.text()));

            JsonNode action;
            try {
                if (reply.truncated()) {
                    throw new IllegalArgumentException("risposta interrotta dal limite di token");
                }
                action = ModelJson.object(reply.text());
            } catch (IllegalArgumentException e) {
                // il modello può sbagliare formato: gli si dice cosa non va e gli si lascia riprovare, dentro il limite di passi
                steps.add(step, "errore", "", e.getMessage());
                messages.add(ChatMessage.user("Errore: " + e.getMessage() + ". Rispondi solo con un oggetto JSON nel formato indicato."));
                continue;
            }
            String name = ModelJson.text(action, "action");
            if (name.equals("final")) {
                String answer = ModelJson.text(action, "answer");
                if (answer.isEmpty()) {
                    steps.add(step, "errore", "", "azione final senza il campo answer");
                    messages.add(ChatMessage.user("Errore: manca il campo \"answer\". Riscrivi l'azione final con la risposta."));
                    continue;
                }
                return new AgentResult(answer, steps.list(), step, inTokens, outTokens, true);
            }
            JsonNode input = action.path("input");
            steps.add(step, "strumento", name, Trace.abbreviate(input.toString()));
            ToolBox.Outcome outcome = toolBox.execute(name, input);
            if (outcome.failed()) {
                steps.add(step, "errore", name, outcome.detail());
            }
            steps.add(step, "risultato", name, Trace.abbreviate(outcome.content()));
            messages.add(ChatMessage.user("Risultato di " + name + ": " + outcome.content()));
        }
        steps.add(maxSteps, "errore", "", "limite di " + maxSteps + " passi raggiunto senza una risposta");
        return new AgentResult("Non sono riuscito a rispondere entro " + maxSteps
                + " passi: prova a riformulare la domanda in modo più preciso.", steps.list(), maxSteps, inTokens, outTokens, false);
    }
}
