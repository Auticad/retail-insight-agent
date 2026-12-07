package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.auticad.retail.ai.LlmException;

import java.util.List;

/**
 * Esercizio 26.5: un budget di token. Avvolge un ToolLlm qualunque e interrompe l'agente quando i token spesi superano il limite.
 * È il «decorator»: ha la stessa interfaccia dell'oggetto che avvolge, quindi l'agente non se ne accorge.
 */
public final class BudgetedLlm implements ToolLlm {

    private final ToolLlm inner;
    private final int maxTokens;
    private int used;

    public BudgetedLlm(ToolLlm inner, int maxTokens) {
        this.inner = inner;
        this.maxTokens = maxTokens;
    }

    @Override
    public Turn chat(ArrayNode messages, List<Tool> tools, List<String> stop) {
        if (used > maxTokens) {
            // il controllo è PRIMA della chiamata: si smette di spendere, non si scopre a posteriori di aver speso troppo
            throw new LlmException("budget di " + maxTokens + " token superato (" + used + " usati)", 0, null);
        }
        Turn turn = inner.chat(messages, tools, stop);
        used += turn.inputTokens() + turn.outputTokens();
        return turn;
    }

    @Override
    public String describe() {
        return inner.describe();
    }

    public int used() {
        return used;
    }
}
