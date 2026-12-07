package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ReAct testuale (Reasoning + Acting): il modello alterna pensiero e azione nel formato
 * {@code Thought / Action / Action Input}, il programma esegue l'azione e scrive la riga {@code Observation}.
 *
 * Il punto delicato è la <b>stop sequence</b>: si chiede al servizio di fermare la generazione quando il modello scrive
 * «Observation:», altrimenti il modello continua da solo e INVENTA il risultato dello strumento. Per i servizi che
 * ignorano il parametro {@code stop}, il testo viene comunque tagliato prima di «Observation:» (seconda difesa).
 */
public final class ReactAgent implements AgentRunner {

    static final String OBSERVATION = "Observation:";
    private static final Pattern ACTION = Pattern.compile("Action:\\s*([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern INPUT = Pattern.compile("Action Input:\\s*(\\{.*\\})", Pattern.DOTALL);
    private static final Pattern NEXT_CYCLE = Pattern.compile("\\R\\s*(Thought|Action|Action Input|Observation):");
    private static final Pattern FINAL = Pattern.compile("Final Answer:\\s*(.+)", Pattern.DOTALL);

    private final ToolLlm llm;
    private final ToolBox toolBox;
    private final String intro;
    private final int maxSteps;
    private final Consumer<AgentStep> tracer;

    public ReactAgent(ToolLlm llm, List<Tool> tools, String domainPrompt, int maxSteps, Consumer<AgentStep> tracer) {
        this.llm = Objects.requireNonNull(llm, "modello obbligatorio");
        this.toolBox = new ToolBox(tools);
        this.intro = Objects.requireNonNull(domainPrompt, "prompt obbligatorio");
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps deve essere almeno 1: " + maxSteps);
        }
        this.maxSteps = maxSteps;
        this.tracer = tracer;
    }

    String systemPrompt() {
        String docs = toolBox.tools().stream()
                .map(t -> "- " + t.name() + ": " + t.description() + " Parametri: " + t.parameters().path("properties"))
                .collect(Collectors.joining("\n"));
        return intro + """


                Rispondi alla domanda usando gli strumenti. Formato OBBLIGATORIO, una azione per volta:
                Thought: ragionamento breve su che cosa ti serve
                Action: nome_strumento
                Action Input: {"parametro": "valore"}
                Dopo "Action Input" FERMATI: riceverai una riga "Observation: <risultato>". Non scriverla tu.
                Quando hai tutti i dati scrivi:
                Thought: ho le informazioni necessarie
                Final Answer: la risposta in italiano, con i numeri
                Strumenti disponibili:
                """ + docs;
    }

    @Override
    public AgentResult run(String question, List<ChatMessage> history) {
        StringBuilder transcript = new StringBuilder();
        if (!history.isEmpty()) {
            transcript.append("Conversazione precedente:\n");
            history.forEach(m -> transcript.append(m.role().equals("user") ? "Utente: " : "Assistente: ")
                    .append(m.content()).append('\n'));
            transcript.append('\n');
        }
        transcript.append("Domanda: ").append(question).append('\n');

        Trace steps = new Trace(tracer);
        int inTokens = 0;
        int outTokens = 0;
        for (int step = 1; step <= maxSteps; step++) {
            var messages = toolBox.mapper().createArrayNode();
            messages.addObject().put("role", "system").put("content", systemPrompt());
            messages.addObject().put("role", "user").put("content", transcript.toString());
            Turn turn = llm.chat(messages, null, List.of(OBSERVATION));
            inTokens += turn.inputTokens();
            outTokens += turn.outputTokens();
            String text = cutAtObservation(turn.content());
            steps.add(step, "modello", "", Trace.abbreviate(text));
            transcript.append(text).append('\n');

            Parsed parsed = parse(text);
            if (parsed.finalAnswer != null) {
                return new AgentResult(parsed.finalAnswer, steps.list(), step, inTokens, outTokens, true);
            }
            String observation;
            if (parsed.action == null) {
                steps.add(step, "errore", "", "formato non valido: né Action né Final Answer");
                observation = "formato non valido: scrivi Action e Action Input, oppure Final Answer";
            } else {
                steps.add(step, "strumento", parsed.action, Trace.abbreviate(String.valueOf(parsed.input)));
                ToolBox.Outcome outcome = toolBox.execute(parsed.action, parsed.input == null ? "{}" : parsed.input);
                if (outcome.failed()) {
                    steps.add(step, "errore", parsed.action, outcome.detail());
                }
                steps.add(step, "risultato", parsed.action, Trace.abbreviate(outcome.content()));
                observation = outcome.content();
            }
            transcript.append(OBSERVATION).append(' ').append(observation).append('\n');
        }
        steps.add(maxSteps, "errore", "", "limite di " + maxSteps + " passi raggiunto senza una risposta");
        return new AgentResult("Non sono riuscito a rispondere entro " + maxSteps
                + " passi: prova a riformulare la domanda in modo più preciso.", steps.list(), maxSteps, inTokens, outTokens, false);
    }

    /** Ciò che il modello scrive dopo «Observation:» è inventato: si butta. */
    static String cutAtObservation(String text) {
        int i = text.indexOf(OBSERVATION);
        return (i < 0 ? text : text.substring(0, i)).strip();
    }

    /** La risposta finale finisce dove il modello ricomincia un nuovo ciclo: tutto ciò che segue è rumore. */
    private static String trimAnswer(String text) {
        Matcher next = NEXT_CYCLE.matcher(text);
        return (next.find() ? text.substring(0, next.start()) : text).strip();
    }

    record Parsed(String action, String input, String finalAnswer) {
    }

    /**
     * Interpreta un passo. Se il testo contiene sia un'azione sia una risposta finale, vince quello che compare per primo:
     * una «Final Answer» scritta dopo un'azione non eseguita sarebbe costruita su dati che non esistono ancora.
     */
    static Parsed parse(String text) {
        Matcher action = ACTION.matcher(text);
        Matcher fin = FINAL.matcher(text);
        boolean hasAction = action.find();
        boolean hasFinal = fin.find();
        if (hasFinal && (!hasAction || fin.start() < action.start())) {
            return new Parsed(null, null, trimAnswer(fin.group(1)));
        }
        if (!hasAction) {
            return new Parsed(null, null, null);
        }
        Matcher input = INPUT.matcher(text.substring(action.end()));
        return new Parsed(action.group(1), input.find() ? input.group(1) : null, null);
    }
}
