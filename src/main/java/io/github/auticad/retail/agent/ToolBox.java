package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * L'insieme degli strumenti di un agente e il modo sicuro di eseguirli, uguale per tutte le modalità
 * (tool calling, azioni JSON, ReAct): trova lo strumento, legge e controlla gli argomenti, serializza il risultato.
 *
 * Non lancia mai eccezioni per un errore dello strumento: l'errore è un'informazione per il modello, e lo si restituisce
 * come {@code {"errore": "..."}}. Il dettaglio tecnico, che il modello non deve vedere, resta in {@link Outcome#detail()}.
 */
public final class ToolBox {

    /** Oltre questa lunghezza un risultato viene sostituito da un'anteprima: un risultato enorme riempie il contesto. */
    static final int MAX_RESULT_CHARS = 6_000;

    /**
     * @param content testo JSON da rimandare al modello (risultato oppure {"errore": ...})
     * @param failed  vero se è un errore
     * @param detail  per la traccia: il messaggio d'errore completo, vuoto se tutto è andato bene
     */
    public record Outcome(String content, boolean failed, String detail) {
    }

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public ToolBox(List<Tool> toolList) {
        for (Tool t : toolList) {
            if (tools.put(t.name(), t) != null) {
                throw new IllegalArgumentException("strumento duplicato: " + t.name());
            }
        }
    }

    public List<Tool> tools() {
        return List.copyOf(tools.values());
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    public Outcome execute(String name, String argumentsJson) {
        Tool tool = tools.get(name);
        if (tool == null) {
            return failure("strumento sconosciuto: " + name + ". Strumenti disponibili: " + String.join(", ", tools.keySet()));
        }
        JsonNode args;
        try {
            args = argumentsJson == null || argumentsJson.isBlank() ? mapper.createObjectNode() : mapper.readTree(argumentsJson);
        } catch (Exception e) {
            return failure("gli argomenti non sono JSON valido; invia un oggetto JSON");
        }
        return execute(tool, args);
    }

    public Outcome execute(String name, JsonNode args) {
        Tool tool = tools.get(name);
        if (tool == null) {
            return failure("strumento sconosciuto: " + name + ". Strumenti disponibili: " + String.join(", ", tools.keySet()));
        }
        return execute(tool, args);
    }

    private Outcome execute(Tool tool, JsonNode args) {
        if (args == null || args.isMissingNode() || args.isNull()) {
            args = mapper.createObjectNode();
        }
        if (!args.isObject()) {
            return failure("gli argomenti devono essere un oggetto JSON");
        }
        try {
            return new Outcome(limit(mapper.writeValueAsString(tool.execute(args))), false, "");
        } catch (IllegalArgumentException e) {
            // argomenti non validi: il messaggio è scritto per il modello, che può correggere e riprovare
            return failure(e.getMessage());
        } catch (Exception e) {
            // errore interno: il dettaglio va nella traccia per chi sviluppa, il modello riceve solo l'essenziale
            return new Outcome(errorJson("lo strumento non è riuscito a eseguire la richiesta; non riprovare con gli stessi argomenti"),
                    true, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private Outcome failure(String message) {
        return new Outcome(errorJson(message), true, message);
    }

    private String errorJson(String message) {
        return mapper.createObjectNode().put("errore", message).toString();
    }

    /** Un risultato troppo lungo diventa un'anteprima con l'avviso di restringere la richiesta. */
    private String limit(String json) {
        if (json.length() <= MAX_RESULT_CHARS) {
            return json;
        }
        ObjectNode cut = mapper.createObjectNode();
        cut.put("troncato", true);
        cut.put("avviso", "risultato troppo lungo (" + json.length() + " caratteri): restringi il periodo o i filtri");
        cut.put("anteprima", json.substring(0, MAX_RESULT_CHARS / 2));
        return cut.toString();
    }
}
