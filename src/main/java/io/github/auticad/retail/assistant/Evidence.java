package io.github.auticad.retail.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.ai.NumberGuard;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Le prove su cui si regge una risposta: che cosa hanno restituito gli strumenti e quali documenti sono stati letti.
 *
 * Avvolge gli strumenti e registra ogni risultato per intero (la traccia dell'agente li abbrevia, qui servono completi).
 * Da qui si ricavano i numeri che una risposta può citare senza inventarli (quelli degli strumenti, dei documenti
 * recuperati e della domanda) e le fonti da mostrare. Un'istanza serve una richiesta alla volta.
 */
public final class Evidence {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** Campi che descrivono la ricerca, non l'azienda: i loro numeri non rendono ammissibile un numero della risposta. */
    private static final Set<String> METADATA = Set.of("score");

    private final List<String> results = new ArrayList<>();
    private final Set<String> sources = new LinkedHashSet<>();
    private final Set<Double> numbers = new LinkedHashSet<>();

    public void clear() {
        results.clear();
        sources.clear();
        numbers.clear();
    }

    /** I numeri scritti nella domanda sono ammessi: l'utente li ha forniti lui («sconto del 25%»). */
    public void addQuestion(String question) {
        numbers.addAll(NumberGuard.numbersIn(question));
    }

    /** Restituisce gli stessi strumenti, ma ognuno registra qui i propri risultati. */
    public List<Tool> wrap(List<Tool> tools) {
        return tools.stream().map(this::wrap).toList();
    }

    private Tool wrap(Tool tool) {
        return Tool.of(tool.name(), tool.description(), tool.parameters(), args -> {
            Object result = tool.execute(args);
            record(result);
            return result;
        });
    }

    private void record(Object result) {
        try {
            JsonNode node = MAPPER.valueToTree(result);
            results.add(node.toString());
            collect(node);
        } catch (IllegalArgumentException e) {
            results.add(String.valueOf(result));
        }
    }

    private void collect(JsonNode node) {
        if (node.isNumber()) {
            numbers.add(Math.abs(node.asDouble()));
        } else if (node.isTextual()) {
            // il testo di un documento usa la scrittura italiana: «1.000», «10,5%»
            numbers.addAll(NumberGuard.numbersIn(node.asText()));
        } else if (node.isContainerNode()) {
            node.fields().forEachRemaining(e -> {
                if (e.getKey().equals("source") && e.getValue().isTextual()) {
                    sources.add(e.getValue().asText());
                }
                if (METADATA.contains(e.getKey())) {
                    return;       // il punteggio di somiglianza non è un dato dell'azienda: una risposta che lo ripete non è «spiegata»
                }
                collect(e.getValue());
            });
            if (node.isArray()) {
                node.forEach(this::collect);
            }
        }
    }

    public Set<Double> numbers() {
        return Set.copyOf(numbers);
    }

    public List<String> sources() {
        return List.copyOf(sources);
    }

    /** I risultati registrati, uno per chiamata: servono a chi deve correggere una risposta o a chi la verifica. */
    public List<String> results() {
        return List.copyOf(results);
    }
}
