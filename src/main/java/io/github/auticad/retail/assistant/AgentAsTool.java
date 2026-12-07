package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.agent.JsonSchema;
import io.github.auticad.retail.agent.Tool;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Un agente specializzato offerto a un altro agente come se fosse uno strumento: l'agente principale decide da solo se e quando
 * chiamarlo, invece di un router che decide prima. Più flessibile (può chiamarne due, uno dopo l'altro, in base a ciò che scopre)
 * ma meno prevedibile e meno misurabile: la scelta è dentro un modello, non in una classificazione che si può contare.
 *
 * L'agente interno lavora con i suoi strumenti e la sua memoria: all'esterno vede solo una domanda e restituisce una risposta.
 * Se i suoi strumenti sono avvolti da {@link Evidence}, numeri e fonti restano registrati e la verifica finale li vede.
 */
public final class AgentAsTool {

    private static final int MAX_QUESTION_CHARS = 500;

    private AgentAsTool() {
    }

    public static Tool of(String name, String description, AgentRunner agent) {
        return Tool.of(name, description,
                JsonSchema.object().string("question", "La domanda completa da porre allo specialista, in italiano", true).build(),
                args -> {
                    String question = args.path("question").asText("").strip();
                    if (question.isEmpty()) {
                        throw new IllegalArgumentException("serve il campo question con la domanda per lo specialista");
                    }
                    if (question.length() > MAX_QUESTION_CHARS) {
                        throw new IllegalArgumentException("domanda troppo lunga (" + question.length() + " caratteri, massimo " + MAX_QUESTION_CHARS + ")");
                    }
                    AgentResult result = agent.run(question);
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("answer", result.answer());
                    if (!result.complete()) {
                        out.put("note", "lo specialista non ha concluso: la risposta può essere parziale");
                    }
                    return out;
                });
    }
}
