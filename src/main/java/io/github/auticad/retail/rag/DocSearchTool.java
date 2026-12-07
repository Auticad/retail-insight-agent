package io.github.auticad.retail.rag;

import io.github.auticad.retail.agent.JsonSchema;
import io.github.auticad.retail.agent.Tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo strumento che dà all'agente l'accesso ai documenti aziendali. Il modello decide quando cercare e con quale frase;
 * che cosa si cerca (la tabella, il numero di risultati, la soglia) lo decide il codice.
 */
public final class DocSearchTool {

    public static final String NAME = "search_company_docs";
    private static final int MAX_QUERY_CHARS = 300;

    private DocSearchTool() {
    }

    /** Nomi che i modelli piccoli usano al posto di "query": si accettano, perché il significato è lo stesso. */
    private static final List<String> ALIASES = List.of("query", "question", "q", "text", "search", "domanda", "keywords");

    /**
     * Il testo da cercare. Tollera ciò che i modelli piccoli sbagliano di solito (un altro nome per il campo, o una semplice
     * stringa al posto dell'oggetto) ma non indovina: un oggetto con più campi di testo e nessun nome noto è un errore.
     */
    static String queryFrom(com.fasterxml.jackson.databind.JsonNode args) {
        if (args == null || args.isMissingNode() || args.isNull()) {
            return "";
        }
        if (args.isTextual()) {
            return args.asText().strip();
        }
        for (String alias : ALIASES) {
            String value = args.path(alias).asText("").strip();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String shown(com.fasterxml.jackson.databind.JsonNode args) {
        String text = args == null ? "null" : args.toString();
        return text.length() > 80 ? text.substring(0, 80) + "..." : text;
    }

    public static Tool of(RagService rag, int k) {
        return Tool.of(NAME,
                "Cerca nei documenti interni dell'azienda: policy resi e cambi, sconti, orari dei negozi, procedura di inventario, "
                        + "trasferimenti, privacy dei clienti, cassa, promozioni. Restituisce i passaggi più pertinenti con il nome del documento. "
                        + "Non contiene cifre di vendita.",
                JsonSchema.object()
                        .string("query", "La domanda o le parole chiave da cercare, in italiano (per esempio: reso di un capo scontato)", true)
                        .build(),
                args -> {
                    String query = queryFrom(args);
                    if (query.isEmpty()) {
                        throw new IllegalArgumentException("serve il campo \"query\" con ciò che vuoi cercare, per esempio "
                                + "{\"query\":\"reso di un capo scontato\"}; ho ricevuto " + shown(args));
                    }
                    if (query.length() > MAX_QUERY_CHARS) {
                        throw new IllegalArgumentException("query troppo lunga (" + query.length() + " caratteri, massimo " + MAX_QUERY_CHARS + ")");
                    }
                    List<Map<String, Object>> results = new ArrayList<>();
                    for (ScoredChunk s : rag.search(query, k)) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("source", s.chunk().source());
                        row.put("title", s.chunk().title());
                        row.put("score", Math.round(s.score() * 100) / 100.0);
                        row.put("text", s.chunk().text());
                        results.add(row);
                    }
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("results", results);
                    if (results.isEmpty()) {
                        out.put("note", "nessun documento sufficientemente pertinente: non rispondere a memoria, di' che la regola non è documentata");
                    }
                    return out;
                });
    }
}
