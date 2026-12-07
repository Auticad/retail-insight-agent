package io.github.auticad.retail.rag;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Embedding finto e deterministico: ogni parola (ridotta alle prime 4 lettere) accende una posizione del vettore.
 * Due testi con parole in comune hanno coseno positivo, due testi senza parole in comune hanno coseno vicino a zero.
 * Non capisce i sinonimi, e questo basta per provare tutta la logica (chunking, store, soglia, strumento) senza modello e senza rete.
 */
public class FakeEmbeddings implements EmbeddingClient {

    private final int dimensions;
    public final List<String> embedded = new ArrayList<>();

    public FakeEmbeddings(int dimensions) {
        this.dimensions = dimensions;
    }

    public FakeEmbeddings() {
        this(768);
    }

    @Override
    public float[] embedDocument(String text) {
        embedded.add(text);
        return vector(text);
    }

    @Override
    public float[] embedQuery(String text) {
        return vector(text);
    }

    private float[] vector(String text) {
        float[] v = new float[dimensions];
        String plain = Normalizer.normalize(text.toLowerCase(Locale.ITALY), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String word : plain.split("[^a-z0-9]+")) {
            if (word.length() >= 3) {
                String stem = word.substring(0, Math.min(4, word.length()));
                v[Math.floorMod(stem.hashCode(), dimensions)] += 1;
            }
        }
        return Vectors.normalize(v);
    }

    @Override
    public String model() {
        return "fake-bow";
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}
