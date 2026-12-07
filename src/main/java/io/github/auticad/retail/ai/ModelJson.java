package io.github.auticad.retail.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Lettura del JSON scritto da un modello: è un input esterno come un altro, quindi nulla è dato per scontato.
 */
public final class ModelJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);     // "{...} e poi prosa" non è JSON valido

    private ModelJson() {
    }

    /**
     * @return l'oggetto JSON contenuto nel testo, tolto l'eventuale blocco markdown che alcuni modelli aggiungono
     * @throws IllegalArgumentException se il testo non è un oggetto JSON
     */
    public static JsonNode object(String text) {
        String clean = text.strip();
        if (clean.startsWith("```")) {
            clean = clean.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "");
        }
        try {
            JsonNode node = MAPPER.readTree(clean);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("JSON non valido: serve un oggetto");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON non valido: " + e.getOriginalMessage(), e);
        }
    }

    /** Il valore testuale di un campo, o stringa vuota se manca o non è un testo. */
    public static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.asText().strip() : "";
    }
}
