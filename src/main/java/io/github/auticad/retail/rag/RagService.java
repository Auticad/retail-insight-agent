package io.github.auticad.retail.rag;

import io.github.auticad.retail.exception.DatabaseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Indicizzazione e ricerca dei documenti aziendali: la parte «Retrieval» di un sistema RAG.
 * La generazione (il modello che scrive la risposta con i frammenti in mano) sta negli agenti, che chiamano questa classe
 * attraverso lo strumento {@code search_company_docs}.
 */
public final class RagService {

    public static final int DEFAULT_K = 3;
    /** Punto di partenza: va calibrato sul proprio modello e sui propri documenti (vedi l'esercizio sulla soglia). */
    public static final double DEFAULT_MIN_SCORE = 0.5;

    /** Un frammento fermato dal controllo: non è entrato nell'indice e aspetta la lettura di una persona. */
    public record Quarantined(String source, int index, List<String> reasons, String text) {
    }

    /** Esito di un'indicizzazione. */
    public record IndexReport(int documents, int chunks, List<Quarantined> quarantined) {
        public IndexReport {
            quarantined = List.copyOf(quarantined);
        }
    }

    private final EmbeddingClient embeddings;
    private final VectorStore store;
    private final Chunker chunker;
    private final double minScore;

    public RagService(EmbeddingClient embeddings, VectorStore store, Chunker chunker, double minScore) {
        this.embeddings = Objects.requireNonNull(embeddings);
        this.store = Objects.requireNonNull(store);
        this.chunker = Objects.requireNonNull(chunker);
        if (minScore < -1 || minScore > 1) {
            throw new IllegalArgumentException("la soglia è un coseno, tra -1 e 1: " + minScore);
        }
        this.minScore = minScore;
    }

    public RagService(EmbeddingClient embeddings, VectorStore store) {
        this(embeddings, store, new Chunker(), DEFAULT_MIN_SCORE);
    }

    public double minScore() {
        return minScore;
    }

    public EmbeddingClient embeddings() {
        return embeddings;
    }

    /** Indicizza tutti i file .md e .txt della cartella (non delle sottocartelle). */
    public IndexReport indexDirectory(Path directory) throws IOException, DatabaseException {
        List<Path> files;
        try (Stream<Path> list = Files.list(directory)) {
            files = list.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().matches("(?i).+\\.(md|txt)"))
                    .sorted().toList();
        }
        if (files.isEmpty()) {
            throw new IOException("nessun documento .md o .txt in " + directory.toAbsolutePath());
        }
        int documents = 0;
        int chunks = 0;
        List<Quarantined> quarantined = new ArrayList<>();
        for (Path file : files) {
            IndexReport r = indexText(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8));
            documents += r.documents();
            chunks += r.chunks();
            quarantined.addAll(r.quarantined());
        }
        return new IndexReport(documents, chunks, quarantined);
    }

    /** Indicizza un documento; i frammenti sospetti vanno in quarantena invece che nell'indice. */
    public IndexReport indexText(String source, String text) throws DatabaseException {
        List<Chunk> accepted = new ArrayList<>();
        List<Quarantined> quarantined = new ArrayList<>();
        for (Chunk chunk : chunker.split(source, text)) {
            List<String> reasons = ChunkScreen.check(chunk.embeddingText());
            if (reasons.isEmpty()) {
                accepted.add(chunk);
            } else {
                quarantined.add(new Quarantined(source, chunk.index(), reasons, chunk.text()));
            }
        }
        List<float[]> vectors = accepted.isEmpty() ? List.of()
                : embeddings.embedDocuments(accepted.stream().map(Chunk::embeddingText).toList());
        List<Embedded> embedded = new ArrayList<>();
        for (int i = 0; i < accepted.size(); i++) {
            embedded.add(new Embedded(accepted.get(i), vectors.get(i)));
        }
        store.replaceSource(source, embeddings.model(), embedded);
        return new IndexReport(1, embedded.size(), quarantined);
    }

    /** I frammenti più vicini alla domanda con somiglianza almeno pari alla soglia. */
    public List<ScoredChunk> search(String question, int k) throws DatabaseException {
        return searchAll(question, k).stream().filter(s -> s.score() >= minScore).toList();
    }

    /** Come {@link #search} ma senza soglia: serve a misurare (recall@k) e a calibrare la soglia. */
    public List<ScoredChunk> searchAll(String question, int k) throws DatabaseException {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("la domanda è vuota");
        }
        Set<String> indexed = store.models();
        if (!indexed.isEmpty() && !indexed.equals(Set.of(embeddings.model()))) {
            throw new IllegalStateException("l'indice è stato costruito con " + indexed + " ma ora il modello di embedding è "
                    + embeddings.model() + ": vettori di modelli diversi non sono confrontabili, indicizza di nuovo i documenti");
        }
        return store.search(embeddings.embedQuery(question), k);
    }

    public int indexedChunks() throws DatabaseException {
        return store.count();
    }
}
