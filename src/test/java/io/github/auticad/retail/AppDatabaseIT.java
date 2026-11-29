package io.github.auticad.retail;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.db.PostgresIT;
import io.github.auticad.retail.io.ConsoleIO;
import io.github.auticad.retail.weather.WeatherClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

/** Il percorso completo del menu su un PostgreSQL vero: CSV, import, cambio di sorgente, analisi SQL. */
class AppDatabaseIT extends PostgresIT {

    private static Db db;

    @BeforeAll
    static void createDatabase() throws Exception {
        db = newDatabase();
        applyFile(db, "db/migrations/V2__categories.sql");
    }

    @BeforeEach
    void emptyTable() throws Exception {
        execute(db, "TRUNCATE sales RESTART IDENTITY");        // ogni test parte da una tabella vuota
    }

    private static String esegui(String input) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, LocalDate.of(2026, 11, 10), Path.of("data", "sales.csv"), db, WeatherClient.openMeteo()).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void importSwitchSourceAndSqlAnalysisWorkTogether() throws Exception {
        // 13 con la tabella vuota: sorgente invariata. 14: import. 13: ora legge dal database. 15/4: variazione mensile.
        String out = esegui("13\n2\n14\ns\n13\n2\n15\n4\n0\n");

        assertTrue(out.contains("La tabella sales è vuota: importa prima il CSV"), out);
        assertTrue(out.contains("5.019 vendite valide, 0 righe scartate"), out);
        assertTrue(out.contains("5.019 vendite scritte"), out);
        assertTrue(out.contains("5.019 vendite caricate da database"), out);
        assertEquals(5019, count(db, "sales"));
        assertTrue(out.contains("n.d."), out);                                 // primo mese di ogni negozio
        assertTrue(out.contains("-10,56"), out);                               // Monza, novembre
        assertTrue(out.contains("+12,90"), out);                               // Monza, ottobre
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void secondImportWithReplaceKeepsTheCountStable() throws Exception {
        esegui("14\ns\n0\n");
        esegui("14\ns\n0\n");
        assertEquals(5019, count(db, "sales"));          // sostituire, non sommare
    }

    @Test
    void topProductsAndCategoriesFromTheDatabase() {
        esegui("14\ns\n0\n");
        String out = esegui("15\n2\n2026-11-01\n2026-11-30\n3\n15\n3\n\n\n0\n");
        assertTrue(out.contains("GI-06  Giacca imbottita"), out);
        assertTrue(out.contains("32.191,19"), out);
        assertTrue(out.contains("accessori"), out);
        assertTrue(out.contains("62,04"), out);
    }
}
