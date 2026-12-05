package io.github.auticad.retail.ai;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.auticad.retail.exception.DataImportException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * L'insieme di valutazione del classificatore: un oggetto JSON per riga, con il testo e i valori accettabili.
 * I casi usano lo stesso prompt dell'applicazione: si misura quello che gira davvero.
 */
public final class EvalCases {

    /** Per i casi ambigui le liste dei valori accettabili contengono più di un elemento. */
    public record Item(String id, String tipo, String text, List<String> categorie, List<String> sentiment) {

        public boolean accepts(ReviewClassifier.Classification c) {
            return !c.daRivedere() && categorie.contains(c.categoria()) && sentiment.contains(c.sentiment());
        }

        public EvalHarness.Case toCase() {
            return new EvalHarness.Case(id, ReviewClassifier.systemPrompt(), ReviewClassifier.userMessage(text),
                    raw -> accepts(ReviewClassifier.parse(raw)));
        }
    }

    private EvalCases() {
    }

    public static List<Item> load(Path file) throws DataImportException {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataImportException("impossibile leggere " + file, e);
        }
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            try {
                JsonNode n = ModelJson.object(lines.get(i));
                Item item = new Item(ModelJson.text(n, "id"), ModelJson.text(n, "tipo"), ModelJson.text(n, "text"),
                        values(n, "categorie", ReviewClassifier.CATEGORIE),
                        values(n, "sentiment", ReviewClassifier.SENTIMENT));
                if (item.id().isEmpty() || item.text().isEmpty()) {
                    throw new IllegalArgumentException("id o testo mancante");
                }
                out.add(item);
            } catch (IllegalArgumentException e) {
                throw new DataImportException("caso non valido in " + file + ": " + e.getMessage(), i + 1, e);
            }
        }
        return List.copyOf(out);
    }

    private static List<String> values(JsonNode node, String field, List<String> allowed) {
        List<String> out = new ArrayList<>();
        node.path(field).forEach(v -> out.add(v.asText()));
        if (out.isEmpty() || !allowed.containsAll(out)) {
            throw new IllegalArgumentException("valori di \"" + field + "\" non ammessi: " + out);
        }
        return List.copyOf(out);
    }
}
