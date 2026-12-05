package io.github.auticad.retail.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Chiede al modello di commentare una tabella di KPI già calcolata dal codice.
 * Il modello trasforma numeri in frasi: non fa calcoli.
 */
public final class CommentKpi {

    private CommentKpi() {
    }

    /** Commento con il suo testo grezzo, che serve per continuare la conversazione in caso di correzione. */
    public record Answer(KpiComment comment, String raw) {
    }

    public static KpiComment comment(LlmClient llm, String kpiTable) {
        return ask(llm, conversation(kpiTable)).comment();
    }

    /** I due messaggi di partenza: le regole (system) e i dati delimitati (user). */
    static List<ChatMessage> conversation(String kpiTable) {
        return List.of(
                ChatMessage.system(PromptTemplate.load("kpi-commentary").render(Map.of())),
                ChatMessage.user("<kpi>\n" + kpiTable.strip() + "\n</kpi>"));
    }

    /**
     * Chiama il modello e valida la risposta; se non è valida riprova una sola volta spiegando l'errore.
     *
     * @throws IllegalArgumentException se anche il secondo tentativo non è valido
     */
    static Answer ask(LlmClient llm, List<ChatMessage> messages) {
        LlmClient.Reply first = llm.chat(messages);
        try {
            return new Answer(parse(first), first.text());
        } catch (IllegalArgumentException invalid) {
            List<ChatMessage> retry = new ArrayList<>(messages);
            retry.add(ChatMessage.assistant(first.text()));
            retry.add(ChatMessage.user("La risposta non è valida (" + invalid.getMessage()
                    + "). Rispondi di nuovo solo con il JSON corretto."));
            LlmClient.Reply second = llm.chat(retry);
            try {
                return new Answer(parse(second), second.text());
            } catch (IllegalArgumentException again) {
                throw new IllegalArgumentException("il modello non ha prodotto un commento valido in due tentativi: "
                        + again.getMessage(), again);
            }
        }
    }

    private static KpiComment parse(LlmClient.Reply reply) {
        if (reply.truncated()) {
            throw new IllegalArgumentException("risposta troncata (finish_reason=length): sii più breve");
        }
        return KpiComment.parse(reply.text());
    }
}
