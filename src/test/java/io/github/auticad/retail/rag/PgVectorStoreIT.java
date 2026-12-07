package io.github.auticad.retail.rag;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.exception.DatabaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** pgvector su un PostgreSQL vero: la stessa ricerca dello store in memoria, fatta dal database. */
class PgVectorStoreIT extends PostgresIT {

    private Db owner;
    private Db agent;
    private final FakeEmbeddings embeddings = new FakeEmbeddings();

    @BeforeEach
    void freshDatabase() throws Exception {
        owner = newDatabase();
        applyFile(owner, "db/migrations/V2__categories.sql");
        applyFile(owner, "db/migrations/V3__agent_readonly.sql");
        applyFile(owner, "db/migrations/V5__doc_chunks.sql");
        agent = owner.withCredentials("agent_ro", "agent_ro_dev");
    }

    private RagService indexed() throws Exception {
        RagService rag = new RagService(embeddings, new PgVectorStore(owner, 768), new Chunker(), 0.2);
        assertEquals(12, rag.indexDirectory(Path.of("docs/company")).chunks());
        return rag;
    }

    @Test
    void indexingAndSearchingWorkAndTheReadOnlyUserCanSearch() throws Exception {
        indexed();
        RagService search = new RagService(embeddings, new PgVectorStore(agent, 768), new Chunker(), 0.2);
        List<ScoredChunk> found = search.search("entro quanti giorni si può rendere un capo a prezzo pieno", 3);
        assertEquals("policy-resi.md", found.get(0).chunk().source());
        assertTrue(found.get(0).chunk().text().contains("30 giorni"));
        assertTrue(found.get(0).score() > 0.2 && found.get(0).score() <= 1.0001);
    }

    @Test
    void theDatabaseGivesTheSameRankingAsTheInMemoryStore() throws Exception {
        RagService pg = indexed();
        RagService memory = new RagService(embeddings, new InMemoryVectorStore(), new Chunker(), 0.2);
        memory.indexDirectory(Path.of("docs/company"));
        for (String q : List.of("sconto dipendenti non cumulabile", "domenica aperti Monza Seregno", "inventario differenze 48 ore",
                "buono reso valido mesi", "contante in cassa a fine turno")) {
            List<ScoredChunk> a = pg.searchAll(q, 4);
            List<ScoredChunk> b = memory.searchAll(q, 4);
            // a parità di punteggio l'ordine non è definito (né in memoria né nel database): si confrontano i punteggi
            // e, per il primo posto, anche il frammento
            assertEquals(b.size(), a.size(), q);
            for (int i = 0; i < a.size(); i++) {
                assertEquals(b.get(i).score(), a.get(i).score(), 1e-4, q);
            }
            assertEquals(b.get(0).chunk().source() + b.get(0).chunk().index(), a.get(0).chunk().source() + a.get(0).chunk().index(), q);
        }
    }

    @Test
    void indexingAgainReplacesInsteadOfDuplicating() throws Exception {
        RagService rag = indexed();
        rag.indexDirectory(Path.of("docs/company"));
        assertEquals(12, count(owner, "doc_chunks"));
        rag.indexText("policy-resi.md", "# Resi\nUna sola riga.\n");
        assertEquals(12 - 2 + 1, count(owner, "doc_chunks"));
    }

    @Test
    void theReadOnlyUserCannotWriteOrDeleteChunks() throws Exception {
        indexed();
        for (String sql : List.of("DELETE FROM doc_chunks", "UPDATE doc_chunks SET content = 'x'",
                "INSERT INTO doc_chunks (source, chunk_index, title, content, embedding_model, embedding) VALUES ('x', 0, 't', 'c', 'm', array_fill(0, ARRAY[768])::vector)")) {
            try (Connection c = agent.connect(); Statement st = c.createStatement()) {
                SQLException e = assertThrows(SQLException.class, () -> st.execute(sql), sql);
                assertEquals("42501", e.getSQLState());
            }
        }
        assertEquals(12, count(owner, "doc_chunks"));
    }

    @Test
    void aVectorWithTheWrongNumberOfComponentsIsRefusedBeforeAndByTheDatabase() throws Exception {
        PgVectorStore tooSmall = new PgVectorStore(owner, 768);
        Embedded wrong = new Embedded(new Chunk("x.md", 0, "t", "testo"), new float[]{1f, 0f, 0f});
        IllegalArgumentException before = assertThrows(IllegalArgumentException.class, () -> tooSmall.replaceSource("x.md", "m", List.of(wrong)));
        assertTrue(before.getMessage().contains("768"));
        // saltando il controllo del codice, è il database a rifiutare: e il messaggio dice che cosa controllare
        indexed();
        DatabaseException e = assertThrows(DatabaseException.class, () -> new PgVectorStore(owner, 3).search(new float[]{1, 0, 0}, 2));
        assertTrue(e.getMessage().contains("dimensioni"), e.getMessage());
    }

    @Test
    void vectorsFromAnotherModelAreNotComparedWithTheIndex() throws Exception {
        indexed();
        EmbeddingClient other = new FakeEmbeddings() {
            @Override
            public String model() {
                return "altro-modello";
            }
        };
        RagService changed = new RagService(other, new PgVectorStore(owner, 768), new Chunker(), 0.2);
        assertThrows(IllegalStateException.class, () -> changed.search("resi", 3));
        assertEquals(Set.of("fake-bow"), new PgVectorStore(owner, 768).models());
    }

    @Test
    void aMissingTableTellsWhichMigrationToApply() throws Exception {
        Db empty = newDatabase();
        DatabaseException e = assertThrows(DatabaseException.class, () -> new PgVectorStore(empty, 768).count());
        assertTrue(e.isUndefinedTable());
        assertTrue(e.getMessage().contains("V5__doc_chunks.sql"));
    }

    @Test
    void theIndexIsAnHnswIndexOnCosineDistance() throws Exception {
        try (Connection c = owner.connect(); Statement st = c.createStatement();
             var rs = st.executeQuery("SELECT indexdef FROM pg_indexes WHERE tablename = 'doc_chunks' AND indexname = 'doc_chunks_embedding_idx'")) {
            assertTrue(rs.next());
            String def = rs.getString(1);
            assertTrue(def.contains("hnsw") && def.contains("vector_cosine_ops"), def);
        }
    }

    @Test
    void sourcesAreListedAlphabetically() throws Exception {
        indexed();
        List<String> sources = new PgVectorStore(agent, 768).sources();
        assertEquals(8, sources.size());
        assertEquals(sources.stream().sorted().toList(), sources);
    }
}
