package io.github.auticad.retail;

import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.io.ConsoleIO;
import io.github.auticad.retail.weather.WeatherClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Scanner;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** Le voci 16-18 del menu con un modello finto e senza database. */
class AppAiTest {

    private static final Db DB_SPENTO = new Db("jdbc:postgresql://127.0.0.1:1/retail", "u", "p");

    @TempDir
    Path output;

    private String esegui(String input, Supplier<LlmClient> modello) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, LocalDate.of(2026, 12, 5), Path.of("data", "sales.csv"), DB_SPENTO, WeatherClient.openMeteo(),
                modello, output).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void menuListsTheModelEntries() {
        String out = esegui("0\n", () -> new FakeLlm());
        assertTrue(out.contains("16) Commenta i KPI del mese"));
        assertTrue(out.contains("17) Analizza recensioni"));
        assertTrue(out.contains("18) Report mensile verificato"));
    }

    @Test
    void reviewsAreClassifiedTabulatedAndExported() throws Exception {
        FakeLlm llm = new FakeLlm(
                "{\"categoria\":\"taglie\",\"sentiment\":\"negativo\",\"motivo\":\"m\"}",
                "{\"categoria\":\"servizio\",\"sentiment\":\"positivo\",\"motivo\":\"=1+1\"}",
                "non so");
        String out = esegui("17\n3\n0\n", () -> llm);
        assertTrue(out.contains("Interrogo modello finto"), out);
        assertTrue(out.matches("(?s).*taglie\\s+0\\s+0\\s+1.*"), out);
        assertTrue(out.matches("(?s).*servizio\\s+1\\s+0\\s+0.*"), out);
        assertTrue(out.contains("Da rivedere a mano (risposta del modello non accettata): 1"), out);
        String csv = Files.readString(output.resolve("recensioni_classificate.csv"));
        assertTrue(csv.contains(";'=1+1;"), csv);
        assertEquals(4, csv.lines().count());
    }

    @Test
    void workDoneBeforeAFailureIsKept() throws Exception {
        FakeLlm first = new FakeLlm("{\"categoria\":\"prezzo\",\"sentiment\":\"neutro\",\"motivo\":\"m\"}");
        LlmClient fragile = messages -> {
            if (first.calls() == 0) {
                return first.chat(messages);
            }
            throw new LlmException("HTTP 500", 500, null);
        };
        String out = esegui("17\n3\n0\n", () -> fragile);
        assertTrue(out.contains("Interrotto dopo 1 recensioni su 3: HTTP 500"), out);
        assertEquals(2, Files.readString(output.resolve("recensioni_classificate.csv")).lines().count());
    }

    @Test
    void aModelThatIsOffDoesNotStopTheMenu() {
        LlmClient off = messages -> {
            throw new LlmException("errore di rete (il servizio è acceso?)", LlmException.NETWORK, null);
        };
        String out = esegui("17\n1\n0\n", () -> off);
        assertTrue(out.contains("Modello linguistico non disponibile: errore di rete"), out);
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void aWrongAddressIsReportedOnlyWhenTheModelIsNeeded() {
        Supplier<LlmClient> wrong = () -> {
            throw new IllegalArgumentException("LLM_BASE_URL non valido");
        };
        String out = esegui("17\n1\n0\n", wrong);
        assertTrue(out.contains("Errore: LLM_BASE_URL non valido"), out);
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void kpiCommentNeedsTheDatabase() {
        String out = esegui("16\n\n18\n\n0\n", () -> new FakeLlm());
        assertEquals(2, out.split("Errore: query month_over_month non riuscita", -1).length - 1, out);
    }
}
