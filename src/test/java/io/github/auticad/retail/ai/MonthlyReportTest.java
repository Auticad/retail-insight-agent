package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MonthlyReportTest {

    private static String comment(String sintesi) {
        return "{\"sintesi\":\"" + sintesi + "\",\"tendenza\":\"calo\",\"daVerificare\":[]}";
    }

    private static final String GOOD = comment("Nel 2026 Monza chiude a 78.659 euro, in calo del 10,6%.");
    private static final String BAD = comment("Monza chiude a 80.000 euro.");

    @Test
    void aSupportedCommentIsPublishedAsItIs(@TempDir Path dir) throws Exception {
        FakeLlm llm = new FakeLlm(GOOD);
        KpiSnapshot k = KpiSnapshotTest.sample();
        MonthlyReport.Result r = MonthlyReport.generate(llm, k);
        assertTrue(r.verified());
        assertFalse(r.regenerated());
        Path file = MonthlyReport.write(dir.resolve("output"), k, r, llm.describe());
        assertEquals("report-2026-11.md", file.getFileName().toString());
        String text = Files.readString(file);
        assertTrue(text.contains("| Monza Centro | 78.659,48 | -10,6% |"), text);
        assertTrue(text.contains("intelligenza artificiale: modello finto"), text);
        assertFalse(text.contains("Da rivedere."), text);
    }

    @Test
    void anUnsupportedNumberTriggersOneCorrection() {
        FakeLlm llm = new FakeLlm(BAD, GOOD);
        MonthlyReport.Result r = MonthlyReport.generate(llm, KpiSnapshotTest.sample());
        assertTrue(r.verified());
        assertTrue(r.regenerated());
        assertTrue(llm.lastUserMessage().contains("80.000"), llm.lastUserMessage());
    }

    @Test
    void ifTheNumberStaysTheReportCarriesAWarning() {
        MonthlyReport.Result r = MonthlyReport.generate(new FakeLlm(BAD, BAD), KpiSnapshotTest.sample());
        assertEquals(List.of("80.000"), r.unsupported());
        assertTrue(MonthlyReport.markdown(KpiSnapshotTest.sample(), r, "m").contains("**Da rivedere.**"));
    }

    @Test
    void ifTheCorrectionIsUnreadableTheFirstCommentIsKeptAndFlagged() {
        MonthlyReport.Result r = MonthlyReport.generate(new FakeLlm(BAD, "boh", "boh"), KpiSnapshotTest.sample());
        assertFalse(r.verified());
        assertTrue(r.comment().sintesi().contains("80.000"));
    }

    @Test
    void numbersInTheThingsToCheckAreVerifiedToo() {
        String sneaky = "{\"sintesi\":\"Calo.\",\"tendenza\":\"calo\",\"daVerificare\":[\"i 999 resi\"]}";
        assertEquals(List.of("999"),
                MonthlyReport.generate(new FakeLlm(sneaky, sneaky), KpiSnapshotTest.sample()).unsupported());
    }
}
