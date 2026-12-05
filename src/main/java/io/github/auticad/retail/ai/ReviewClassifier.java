package io.github.auticad.retail.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Classifica le recensioni dei clienti per categoria e sentiment.
 * Prima della chiamata il testo viene pseudonimizzato; dopo, la risposta viene confrontata con i valori ammessi.
 * Il testo di una recensione può contenere istruzioni ostili: la difesa che conta è che il risultato
 * sia solo un'etichetta, che non esegue nulla.
 */
public class ReviewClassifier {

    public static final List<String> CATEGORIE = List.of("prodotto", "taglie", "servizio", "prezzo", "consegna", "altro");
    public static final List<String> SENTIMENT = List.of("positivo", "neutro", "negativo");

    private static final Pattern DELIMITER = Pattern.compile("<\\s*/?\\s*recensione\\s*>", Pattern.CASE_INSENSITIVE);

    /** Esito per una recensione; daRivedere segnala le risposte del modello che non si sono potute accettare. */
    public record Classification(String categoria, String sentiment, String motivo, boolean daRivedere) {

        static Classification rejected(String why) {
            return new Classification("altro", "neutro", why, true);
        }
    }

    private final LlmClient llm;

    public ReviewClassifier(LlmClient llm) {
        this.llm = Objects.requireNonNull(llm);
    }

    public static String systemPrompt() {
        return PromptTemplate.load("review-classifier").render(Map.of(
                "categorie", String.join(", ", CATEGORIE),
                "sentiment", String.join(", ", SENTIMENT)));
    }

    /** Il messaggio con il dato: pseudonimizzato e racchiuso in delimitatori che il testo non può chiudere da sé. */
    public static String userMessage(String review) {
        String masked = Pseudonymizer.mask(review).text();
        return "<recensione>\n" + DELIMITER.matcher(masked).replaceAll(" ") + "\n</recensione>";
    }

    /**
     * Una risposta inaccettabile non ferma l'elaborazione di centinaia di testi: viene marcata da rivedere.
     * Un errore del servizio ({@link LlmException}) invece si propaga.
     */
    public Classification classify(String review) {
        LlmClient.Reply reply = llm.chat(List.of(
                ChatMessage.system(systemPrompt()), ChatMessage.user(userMessage(review))));
        if (reply.truncated()) {
            return Classification.rejected("risposta troncata");
        }
        return parse(reply.text());
    }

    static Classification parse(String raw) {
        JsonNode json;
        try {
            json = ModelJson.object(raw);
        } catch (IllegalArgumentException e) {
            return Classification.rejected("risposta non interpretabile");
        }
        String categoria = ModelJson.text(json, "categoria").toLowerCase(Locale.ROOT);
        String sentiment = ModelJson.text(json, "sentiment").toLowerCase(Locale.ROOT);
        if (!CATEGORIE.contains(categoria) || !SENTIMENT.contains(sentiment)) {
            return Classification.rejected("valori non ammessi: categoria '" + categoria + "', sentiment '" + sentiment + "'");
        }
        return new Classification(categoria, sentiment, ModelJson.text(json, "motivo"), false);
    }

    /** Conteggi per categoria e, dentro ogni categoria, per sentiment. Le risposte da rivedere sono escluse. */
    public static Map<String, Map<String, Long>> crosstab(List<Classification> results) {
        return results.stream()
                .filter(c -> !c.daRivedere())
                .collect(Collectors.groupingBy(Classification::categoria, TreeMap::new,
                        Collectors.groupingBy(Classification::sentiment, TreeMap::new, Collectors.counting())));
    }
}
