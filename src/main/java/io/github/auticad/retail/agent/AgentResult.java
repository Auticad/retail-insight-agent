package io.github.auticad.retail.agent;

import java.util.List;

/**
 * Esito di una richiesta all'agente.
 *
 * @param answer       il testo da mostrare all'utente (anche quando l'agente non è arrivato in fondo)
 * @param steps        la traccia completa
 * @param modelCalls   quante volte è stato interrogato il modello
 * @param inputTokens  token inviati al modello, somma dei giri
 * @param outputTokens token generati dal modello, somma dei giri
 * @param complete     falso se l'agente si è fermato per il limite di giri o per una risposta inutilizzabile
 */
public record AgentResult(String answer, List<AgentStep> steps, int modelCalls,
                          int inputTokens, int outputTokens, boolean complete) {

    public AgentResult {
        steps = List.copyOf(steps);
    }

    public long toolCalls() {
        return steps.stream().filter(s -> s.kind().equals("strumento")).count();
    }
}
