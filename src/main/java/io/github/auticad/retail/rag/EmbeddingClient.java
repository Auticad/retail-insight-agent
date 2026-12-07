package io.github.auticad.retail.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * Astrazione del modello di embedding, come {@code LlmClient} lo è del modello di testo: il resto del programma
 * dipende da questa interfaccia e nei test la implementa un oggetto finto, senza modello e senza rete.
 *
 * I vettori restituiti sono già normalizzati. Documento e domanda si distinguono perché alcuni modelli
 * (nomic-embed-text tra questi) vogliono un prefisso diverso: senza, la qualità del recupero cala.
 */
public interface EmbeddingClient {

    float[] embedDocument(String text);

    float[] embedQuery(String text);

    default List<float[]> embedDocuments(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (String t : texts) {
            out.add(embedDocument(t));
        }
        return out;
    }

    /** Nome del modello: si salva con ogni vettore, perché vettori di modelli diversi non sono confrontabili. */
    String model();

    /** Numero di componenti di ogni vettore: deve coincidere con la colonna {@code vector(N)} del database. */
    int dimensions();

    /** Falso se i testi inviati escono dal computer. */
    default boolean isLocal() {
        return true;
    }
}
