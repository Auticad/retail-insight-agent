package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.LlmException;

/**
 * Una conversazione con l'agente: ogni domanda arriva con la memoria dei turni precedenti, ogni risposta completa la arricchisce.
 * Un'unica classe per qualunque agente e qualunque memoria: le due parti si scelgono e si provano separatamente.
 */
public final class ChatSession {

    private final AgentRunner agent;
    private final ConversationMemory memory;

    public ChatSession(AgentRunner agent, ConversationMemory memory) {
        this.agent = agent;
        this.memory = memory;
    }

    public AgentResult ask(String question) {
        AgentResult result = agent.run(question, memory.history());
        // nella memoria entrano solo scambi riusciti: una risposta di scuse («non sono riuscito...») inquinerebbe i turni seguenti
        // e i risultati intermedi degli strumenti non servono più, perché la risposta finale li riassume già
        if (result.complete()) {
            try {
                memory.remember(question, result.answer());
            } catch (LlmException e) {
                // una memoria che riassume col modello può fallire DOPO che l'agente ha già risposto: la risposta all'utente non si perde,
                // lo scambio resta in memoria e la compressione si ritenterà alla prossima domanda
            }
        }
        return result;
    }
}
