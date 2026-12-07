package io.github.auticad.retail.rag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryVectorStoreTest {

    private static Embedded item(String source, int index, float... v) {
        return new Embedded(new Chunk(source, index, "t", "testo " + source + index), Vectors.normalize(v));
    }

    @Test
    void searchReturnsTheClosestFirst() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.replaceSource("a", "m", List.of(item("a", 0, 1, 0, 0), item("a", 1, 0, 1, 0)));
        store.replaceSource("b", "m", List.of(item("b", 0, 1, 1, 0)));
        List<ScoredChunk> top = store.search(Vectors.normalize(new float[]{1, 0.2f, 0}), 2);
        assertEquals(2, top.size());
        assertEquals("a", top.get(0).chunk().source());
        assertEquals("b", top.get(1).chunk().source());
        assertTrue(top.get(0).score() > top.get(1).score());
    }

    @Test
    void replacingADocumentDoesNotDuplicateItsChunks() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.replaceSource("a", "m", List.of(item("a", 0, 1, 0), item("a", 1, 0, 1)));
        store.replaceSource("a", "m", List.of(item("a", 0, 1, 1)));
        assertEquals(1, store.count());
        store.replaceSource("a", "m", List.of());
        assertEquals(0, store.count());
        assertTrue(store.sources().isEmpty());
    }

    @Test
    void kLargerThanTheStoreReturnsEverythingAndZeroIsRefused() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.replaceSource("a", "m", List.of(item("a", 0, 1, 0)));
        assertEquals(1, store.search(new float[]{1, 0}, 10).size());
        assertThrows(IllegalArgumentException.class, () -> store.search(new float[]{1, 0}, 0));
    }

    @Test
    void itRemembersWhichModelsBuiltTheVectors() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.replaceSource("a", "nomic", List.of(item("a", 0, 1, 0)));
        store.replaceSource("b", "altro", List.of(item("b", 0, 0, 1)));
        assertEquals(Set.of("nomic", "altro"), store.models());
        assertEquals(List.of("a", "b"), store.sources());
    }
}
