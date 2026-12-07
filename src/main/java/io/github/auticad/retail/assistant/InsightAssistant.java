package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.NumberGuard;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L'assistente completo: un router che smista la domanda, due specialisti (dati e documenti), una composizione
 * quando servono entrambi e un controllo finale dei numeri con una sola riscrittura.
 *
 * Schema: router → [agente sui dati] [agente sui documenti] → composizione → controllo → (riscrittura) → risposta.
 * Il controllo è deterministico (nessun modello giudica un altro modello), quindi costa niente e non si lascia persuadere.
 * Verifica due cose: che ogni numero venga da uno strumento o dalla domanda, e che ogni documento citato tra parentesi
 * quadre sia stato davvero recuperato. Se dopo la riscrittura restano problemi, la risposta si restituisce comunque
 * ma marcata come non verificata, e chi la mostra deve dirlo.
 */
public final class InsightAssistant {

    static final String OUT_OF_SCOPE_TEXT = "Posso rispondere solo a domande sui dati di vendita dei negozi e sui documenti aziendali "
            + "(policy resi e sconti, orari, inventario, trasferimenti, privacy, cassa, promozioni).";
    private static final int MAX_REVISIONS = 1;
    /** Una citazione è il nome di un documento tra parentesi quadre: [policy-resi.md]. */
    private static final Pattern CITATION = Pattern.compile("\\[([\\w.-]+\\.(?:md|txt))]");

    private static final String COMPOSE = """
            Scrivi una risposta unica in italiano alla domanda, usando SOLO i due testi forniti: i dati e le regole aziendali.
            Non aggiungere cifre, regole o fonti che non compaiono nei testi. Mantieni le citazioni dei documenti tra parentesi quadre.
            Frasi brevi, tono professionale.""";
    private static final String REVISE = """
            Riscrivi la risposta correggendo gli errori segnalati. Usa SOLO le informazioni dei risultati forniti:
            se una cifra non compare nei risultati, toglila invece di sostituirla con un'altra a memoria.
            Mantieni le citazioni dei documenti tra parentesi quadre. Rispondi con il solo testo della risposta.""";

    private final Router router;
    private final AgentRunner dataAgent;
    private final AgentRunner policyAgent;
    private final LlmClient writer;
    private final Evidence evidence;

    /**
     * @param evidence deve essere lo stesso oggetto che ha avvolto gli strumenti dei due agenti
     * @param writer   il modello che compone e riscrive (non usa strumenti)
     */
    public InsightAssistant(Router router, AgentRunner dataAgent, AgentRunner policyAgent, LlmClient writer, Evidence evidence) {
        this.router = router;
        this.dataAgent = dataAgent;
        this.policyAgent = policyAgent;
        this.writer = writer;
        this.evidence = evidence;
    }

    public Answer ask(String question) {
        return ask(question, List.of());
    }

    public Answer ask(String question, List<ChatMessage> history) {
        evidence.clear();
        evidence.addQuestion(question);
        Router.Decision decision = router.classify(question);
        Tally tally = new Tally();
        tally.modelCalls++;                       // il router è sempre una chiamata, anche se è fallita
        tally.input += decision.inputTokens();
        tally.output += decision.outputTokens();
        Route route = decision.route();

        if (route == Route.OUT_OF_SCOPE) {
            return new Answer(OUT_OF_SCOPE_TEXT, route, false, List.of(), List.of(), List.of(), 0,
                    tally.modelCalls, 0, tally.input, tally.output, true);
        }

        String text;
        switch (route) {
            case DATA -> text = tally.run(dataAgent, question, history);
            case POLICY -> text = tally.run(policyAgent, question, history);
            default -> {
                String data = tally.run(dataAgent, question, history);
                String rules = tally.run(policyAgent, question, history);
                text = compose(question, data, rules, tally);
            }
        }

        List<String> unsupported = NumberGuard.unsupported(text, evidence.numbers());
        List<String> unknown = unknownCitations(text);
        int revisions = 0;
        while ((!unsupported.isEmpty() || !unknown.isEmpty()) && revisions < MAX_REVISIONS) {
            text = revise(question, text, unsupported, unknown, tally);
            revisions++;
            unsupported = NumberGuard.unsupported(text, evidence.numbers());
            unknown = unknownCitations(text);
        }
        return new Answer(text, route, decision.fallback(), citedAndRead(text), unknown, unsupported, revisions,
                tally.modelCalls, tally.toolCalls, tally.input, tally.output, tally.complete);
    }

    private static Set<String> cited(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = CITATION.matcher(text);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    private List<String> citedAndRead(String text) {
        List<String> read = evidence.sources();
        return cited(text).stream().filter(read::contains).toList();
    }

    private List<String> unknownCitations(String text) {
        List<String> read = evidence.sources();
        return new ArrayList<>(cited(text).stream().filter(c -> !read.contains(c)).toList());
    }

    private String compose(String question, String data, String rules, Tally tally) {
        String user = "Domanda: " + question + "\n\nDATI:\n" + data + "\n\nREGOLE AZIENDALI:\n" + rules;
        try {
            return tally.write(writer, COMPOSE, user);
        } catch (RuntimeException e) {
            tally.complete = false;
            // senza compositore si restituiscono i due testi uno dopo l'altro: meno elegante, ma nessuna informazione persa
            return data + "\n\n" + rules;
        }
    }

    private String revise(String question, String text, List<String> unsupported, List<String> unknown, Tally tally) {
        StringBuilder problems = new StringBuilder();
        if (!unsupported.isEmpty()) {
            problems.append("\n\nNumeri che non risultano dai risultati: ").append(String.join(", ", unsupported));
        }
        if (!unknown.isEmpty()) {
            problems.append("\n\nDocumenti citati ma mai letti: ").append(String.join(", ", unknown));
        }
        String user = "Domanda: " + question + "\n\nRisposta da correggere:\n" + text + problems
                + "\n\nRisultati degli strumenti:\n" + String.join("\n", evidence.results());
        try {
            return tally.write(writer, REVISE, user);
        } catch (RuntimeException e) {
            return text;
        }
    }

    /** Contatori di una richiesta. */
    private static final class Tally {
        int modelCalls;
        long toolCalls;
        int input;
        int output;
        boolean complete = true;

        String run(AgentRunner agent, String question, List<ChatMessage> history) {
            AgentResult r = agent.run(question, history);
            modelCalls += r.modelCalls();
            toolCalls += r.toolCalls();
            input += r.inputTokens();
            output += r.outputTokens();
            complete &= r.complete();
            return r.answer();
        }

        String write(LlmClient llm, String system, String user) {
            LlmClient.Reply reply = llm.chat(List.of(ChatMessage.system(system), ChatMessage.user(user)));
            modelCalls++;
            input += reply.inputTokens();
            output += reply.outputTokens();
            return reply.text().strip();
        }
    }
}
