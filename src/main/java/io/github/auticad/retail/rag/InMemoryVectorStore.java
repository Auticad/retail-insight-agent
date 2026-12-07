package io.github.auticad.retail.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Store in memoria: scorre tutti i vettori e li ordina per somiglianza. Va bene per qualche migliaio di frammenti,
 * non conserva niente tra due avvii, e serve soprattutto a capire che cosa fa pgvector (che qui è un indice).
 */
public final class InMemoryVectorStore implements VectorStore {

    private final Map<String, List<Embedded>> bySource = new LinkedHashMap<>();
    private final Map<String, String> modelBySource = new LinkedHashMap<>();

    @Override
    public synchronized void replaceSource(String source, String model, List<Embedded> chunks) {
        if (chunks.isEmpty()) {
            bySource.remove(source);
            modelBySource.remove(source);
            return;
        }
        bySource.put(source, List.copyOf(chunks));
        modelBySource.put(source, model);
    }

    @Override
    public synchronized List<ScoredChunk> search(float[] query, int k) {
        if (k < 1) {
            throw new IllegalArgumentException("k deve essere almeno 1: " + k);
        }
        List<ScoredChunk> all = new ArrayList<>();
        for (List<Embedded> list : bySource.values()) {
            for (Embedded e : list) {
                all.add(new ScoredChunk(e.chunk(), Vectors.dot(query, e.vector())));
            }
        }
        all.sort(Comparator.comparingDouble(ScoredChunk::score).reversed());
        return List.copyOf(all.subList(0, Math.min(k, all.size())));
    }

    @Override
    public synchronized int count() {
        return bySource.values().stream().mapToInt(List::size).sum();
    }

    @Override
    public synchronized Set<String> models() {
        return new TreeSet<>(modelBySource.values());
    }

    @Override
    public synchronized List<String> sources() {
        return bySource.keySet().stream().sorted().toList();
    }
}
