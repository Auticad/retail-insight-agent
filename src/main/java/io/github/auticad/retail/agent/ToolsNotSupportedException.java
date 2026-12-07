package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.LlmException;

/**
 * Il modello (o il servizio) non supporta il tool calling nativo: succede, per esempio, con gemma3 su Ollama.
 * È un errore di configurazione e non si risolve riprovando: la causa è il modello scelto, non la rete.
 */
public class ToolsNotSupportedException extends LlmException {

    private static final long serialVersionUID = 1L;

    public ToolsNotSupportedException(String model, String detail) {
        super("il modello " + model + " non supporta il tool calling nativo (" + detail + "). "
                + "Scegli un modello con supporto agli strumenti (per esempio llama3.2) oppure usa la modalità "
                + "testuale (ReAct o azioni JSON), che funziona con qualsiasi modello.", 400, null);
    }
}
