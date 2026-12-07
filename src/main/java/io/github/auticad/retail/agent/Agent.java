package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.auticad.retail.ai.ChatMessage;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * L'agente con tool calling nativo: un ciclo «il modello chiede, il programma esegue, il modello riceve il risultato»
 * che si ripete finché il modello risponde con del testo oppure si esauriscono i giri.
 *
 * Il codice che sta fuori dal modello è la parte che rende l'agente affidabile: valida gli argomenti, trasforma ogni
 * errore in un messaggio che il modello può leggere e correggere, limita la dimensione dei risultati e il numero di giri.
 */
public final class Agent implements AgentRunner {

    private final ToolLlm llm;
    private final ToolBox toolBox;
    private final String systemPrompt;
    private final int maxTurns;
    private final Consumer<AgentStep> tracer;
    private final ObjectMapper mapper = new ObjectMapper();

    public Agent(ToolLlm llm, List<Tool> toolList, String systemPrompt, int maxTurns, Consumer<AgentStep> tracer) {
        this.llm = Objects.requireNonNull(llm, "modello obbligatorio");
        this.toolBox = new ToolBox(toolList);
        this.systemPrompt = Objects.requireNonNull(systemPrompt, "prompt obbligatorio");
        if (maxTurns < 1) {
            throw new IllegalArgumentException("maxTurns deve essere almeno 1: " + maxTurns);
        }
        this.maxTurns = maxTurns;
        this.tracer = tracer == null ? s -> { } : tracer;
    }

    @Override
    public AgentResult run(String question, List<ChatMessage> history) {
        ArrayNode messages = mapper.createArrayNode();
        messages.addObject().put("role", "system").put("content", systemPrompt);
        for (ChatMessage m : history) {
            messages.addObject().put("role", m.role()).put("content", m.content());
        }
        messages.addObject().put("role", "user").put("content", question);

        Trace steps = new Trace(tracer);
        int inTokens = 0;
        int outTokens = 0;
        List<Tool> offered = toolBox.tools();
        for (int turnNumber = 1; turnNumber <= maxTurns; turnNumber++) {
            Turn turn = llm.chat(messages, offered, null);
            inTokens += turn.inputTokens();
            outTokens += turn.outputTokens();

            if (!turn.wantsTools()) {
                if (turn.content().isBlank()) {
                    steps.add(turnNumber, "errore", "", "il modello ha risposto senza testo e senza strumenti");
                    return new AgentResult("Il modello non ha prodotto una risposta.", steps.list(), turnNumber, inTokens, outTokens, false);
                }
                steps.add(turnNumber, "modello", "", Trace.abbreviate(turn.content()));
                String answer = turn.truncated()
                        ? turn.content() + "\n(risposta interrotta dal limite di token: potrebbe essere incompleta)"
                        : turn.content();
                return new AgentResult(answer, steps.list(), turnNumber, inTokens, outTokens, !turn.truncated());
            }

            // 1) il messaggio dell'assistente con le richieste va rimesso nella cronologia, identico a come è arrivato
            messages.add(turn.assistantMessage());
            // 2) per ogni richiesta, un messaggio «tool» con lo stesso tool_call_id
            for (ToolCall call : turn.toolCalls()) {
                steps.add(turnNumber, "strumento", call.name(), Trace.abbreviate(call.arguments()));
                ToolBox.Outcome outcome = toolBox.execute(call.name(), call.arguments());
                if (outcome.failed()) {
                    steps.add(turnNumber, "errore", call.name(), outcome.detail());
                }
                steps.add(turnNumber, "risultato", call.name(), Trace.abbreviate(outcome.content()));
                ObjectNode toolMessage = messages.addObject();
                toolMessage.put("role", "tool");
                toolMessage.put("tool_call_id", call.id());
                toolMessage.put("content", outcome.content());
            }
        }
        steps.add(maxTurns, "errore", "", "limite di " + maxTurns + " giri raggiunto senza una risposta");
        return new AgentResult("Non sono riuscito a rispondere entro " + maxTurns
                + " passi: prova a riformulare la domanda in modo più preciso.", steps.list(), maxTurns, inTokens, outTokens, false);
    }

}
