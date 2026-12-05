package io.github.auticad.retail;

import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.io.ConsoleIO;
import io.github.auticad.retail.weather.WeatherClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

/** KPI calcolati da un PostgreSQL vero, commentati da un modello finto. */
class AppAiDatabaseIT extends PostgresIT {

    private static Db db;

    @TempDir
    Path output;

    @BeforeAll
    static void createDatabase() throws Exception {
        db = newDatabase();
        applyFile(db, "db/migrations/V2__categories.sql");
        run("14\ns\n0\n", new FakeLlm(), Path.of("target"));
    }

    private static String run(String input, FakeLlm llm, Path folder) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, LocalDate.of(2026, 12, 5), Path.of("data", "sales.csv"), db, WeatherClient.openMeteo(),
                () -> llm, folder).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void theModelReceivesTheFiguresComputedByTheDatabase() {
        FakeLlm llm = new FakeLlm("{\"sintesi\":\"Monza in calo.\",\"tendenza\":\"calo\",\"daVerificare\":[\"Monza\"]}");
        String out = run("16\n\n0\n", llm, output);
        assertTrue(llm.lastUserMessage().contains("Mese: novembre 2026"), llm.lastUserMessage());
        assertTrue(llm.lastUserMessage().contains("Monza Centro | 78.659 | -10,6%"), llm.lastUserMessage());
        assertTrue(out.contains("Tendenza: calo"), out);
        assertTrue(out.contains(" - Monza"), out);
        assertFalse(out.contains("numeri senza riscontro"), out);
    }

    @Test
    void anInventedNumberIsFlaggedInTheCommentToo() {
        FakeLlm llm = new FakeLlm("{\"sintesi\":\"Con 1.234 scontrini.\",\"tendenza\":\"calo\"}");
        assertTrue(run("16\n\n0\n", llm, output).contains("numeri senza riscontro nei dati: 1.234"));
    }

    @Test
    void theVerifiedReportIsWrittenToFile() throws Exception {
        FakeLlm llm = new FakeLlm(
                "{\"sintesi\":\"Monza chiude a 78.659 euro, in calo del 10,6%.\",\"tendenza\":\"calo\"}");
        String out = run("18\n2026-11-15\n0\n", llm, output);
        assertTrue(out.contains("Tutti i numeri citati risultano nei dati."), out);
        String report = Files.readString(output.resolve("report-2026-11.md"));
        assertTrue(report.contains("| Monza Centro | 78.659,48 | -10,6% |"), report);
    }

    @Test
    void aMonthWithoutSalesIsExplainedWithoutCallingTheModel() {
        FakeLlm llm = new FakeLlm();
        String out = run("16\n2025-01-01\n0\n", llm, output);
        assertTrue(out.contains("nessuna vendita nel database per gennaio 2025"), out);
        assertEquals(0, llm.calls());
    }
}
