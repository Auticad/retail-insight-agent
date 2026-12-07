package io.github.auticad.retail.rag;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Preparazione comune degli esercizi 29 e 30. Con la variabile EMBED_FAKE=1 gli esercizi usano un embedding finto
 * (parole in comune, nessun modello, nessuna rete): serve a provare la logica ma NON dice niente sulla qualità del ritrovamento.
 * Senza la variabile usano Ollama con nomic-embed-text, come il programma.
 */
public final class EsRag {

    public static final Path DOCUMENTI = Path.of("docs", "company");

    private EsRag() {
    }

    public static EmbeddingClient embedding() {
        if ("1".equals(System.getenv("EMBED_FAKE"))) {
            System.out.println("[embedding FINTO: parole in comune, solo per provare la logica]");
            return new FakeEmbeddings();
        }
        return OpenAiEmbeddingClient.fromEnv();
    }

    /** Un indice in memoria con tutti i documenti aziendali: serve Ollama acceso, il database no. */
    public static RagService indice(double sogliaMinima) throws Exception {
        RagService rag = new RagService(embedding(), new InMemoryVectorStore(), new Chunker(), sogliaMinima);
        rag.indexDirectory(DOCUMENTI);
        return rag;
    }

    public static String punti(double v) {
        return String.format(Locale.ITALY, "%.3f", v);
    }

    public static void stampa(List<ScoredChunk> trovati) {
        if (trovati.isEmpty()) {
            System.out.println("  (nessun frammento sopra la soglia)");
        }
        for (ScoredChunk s : trovati) {
            String testo = s.chunk().text().replace('\n', ' ');
            System.out.println("  " + punti(s.score()) + "  " + s.chunk().source() + "#" + s.chunk().index() + "  "
                    + (testo.length() > 70 ? testo.substring(0, 70) + "..." : testo));
        }
    }
}
