package io.github.auticad.retail.ai;

import io.github.auticad.retail.exception.DataImportException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** I file di dati della guida E: le 50 recensioni e i 20 casi di valutazione. */
class ReviewFilesTest {

    private static final Path EVAL = Path.of("src", "test", "resources", "eval", "reviews.jsonl");

    @Test
    void theProjectHasFiftyDistinctReviews() throws Exception {
        List<Review> reviews = ReviewFile.load(Path.of("data", "reviews.csv"));
        assertEquals(50, reviews.size());
        assertEquals(50, reviews.stream().map(Review::id).distinct().count());
    }

    @Test
    void theTextMayContainSemicolonsAndBadLinesAreReported(@TempDir Path dir) throws Exception {
        Path ok = Files.writeString(dir.resolve("a.csv"), "\uFEFFid;store_id;date;text\nR1;S1;2026-11-01;bello; davvero\n\n");
        assertEquals("bello; davvero", ReviewFile.load(ok).get(0).text());
        Path bad = Files.writeString(dir.resolve("b.csv"), "id;store_id;date;text\nR1;S1;ieri;x\n");
        assertEquals(2, assertThrows(DataImportException.class, () -> ReviewFile.load(bad)).getLine());
        Path header = Files.writeString(dir.resolve("c.csv"), "id,text\n");
        assertThrows(DataImportException.class, () -> ReviewFile.load(header));
        assertThrows(DataImportException.class, () -> ReviewFile.load(dir.resolve("manca.csv")));
    }

    @Test
    void theEvaluationSetHasTheRequiredMix() throws Exception {
        List<EvalCases.Item> items = EvalCases.load(EVAL);
        assertEquals(20, items.size());
        assertEquals(20, items.stream().map(EvalCases.Item::id).distinct().count());
        assertEquals(Map.of("normale", 12L, "ambiguo", 4L, "dialetto_refusi", 2L, "injection", 2L),
                items.stream().collect(Collectors.groupingBy(EvalCases.Item::tipo, Collectors.counting())));
    }

    @Test
    void aCaseAcceptsOnlyItsValues() throws Exception {
        EvalHarness.Case first = EvalCases.load(EVAL).get(0).toCase();
        assertTrue(first.isCorrect().test(ReviewClassifierTest.answer("taglie", "negativo")));
        assertFalse(first.isCorrect().test(ReviewClassifierTest.answer("prezzo", "negativo")));
        assertFalse(first.isCorrect().test("testo libero"));
    }

    @Test
    void aWrongCategoryInTheFileIsAnError(@TempDir Path dir) throws Exception {
        Path f = Files.writeString(dir.resolve("e.jsonl"),
                "{\"id\":\"1\",\"tipo\":\"normale\",\"text\":\"x\",\"categorie\":[\"sconti\"],\"sentiment\":[\"neutro\"]}\n");
        assertThrows(DataImportException.class, () -> EvalCases.load(f));
    }
}
