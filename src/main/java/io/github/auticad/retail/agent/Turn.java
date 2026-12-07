package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * Un giro di conversazione con il modello: o testo (risposta), o una o più richieste di strumenti.
 *
 * @param assistantMessage il messaggio del modello così come è arrivato: va rimesso nella cronologia prima dei risultati
 *                         degli strumenti, altrimenti l'API rifiuta i messaggi «tool» che non hanno una richiesta a cui rispondere
 * @param finishReason     "stop" (finito), "tool_calls" (vuole strumenti), "length" (tagliato dal limite di token)
 */
public record Turn(ObjectNode assistantMessage, String content, List<ToolCall> toolCalls, String finishReason,
                   int inputTokens, int outputTokens) {

    public Turn {
        toolCalls = List.copyOf(toolCalls);
        content = content == null ? "" : content;
    }

    public boolean wantsTools() {
        return !toolCalls.isEmpty();
    }

    public boolean truncated() {
        return "length".equals(finishReason);
    }
}
