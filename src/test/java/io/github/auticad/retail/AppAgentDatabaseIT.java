package io.github.auticad.retail;

import io.github.auticad.retail.agent.FakeToolLlm;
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
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

/**
 * L'agente sui dati veri: gli strumenti interrogano PostgreSQL con l'utente di sola lettura,
 * il modello è finto (la sua parte è già coperta dai test sull'agente).
 */
class AppAgentDatabaseIT extends PostgresIT {

    private static Db db;

    @TempDir
    Path folder;

    @BeforeAll
    static void createDatabase() throws Exception {
        db = newDatabase();
        applyFile(db, "db/migrations/V2__categories.sql");
        applyFile(db, "db/migrations/V3__agent_readonly.sql");
        applyFile(db, "db/migrations/V4__agent_memory.sql");
        esegui("14\ns\n0\n", db, new FakeToolLlm(), Path.of("target", "logs-it"));
    }

    private static String esegui(String input, Db principale, FakeToolLlm llm, Path logs) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, LocalDate.of(2026, 12, 7), Path.of("data", "sales.csv"), principale, WeatherClient.openMeteo(),
                FakeLlm::new, Path.of("target", "output-it"),
                new App.ConfigurazioneAgente(() -> llm, principale.withCredentials("agent_ro", "agent_ro_dev"), logs)).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void theToolReturnsTheFiguresComputedByTheDatabase() {
        FakeToolLlm llm = new FakeToolLlm()
                .call("c1", "month_over_month", "{\"month\":\"2026-11\",\"store_id\":\"S1\"}")
                .text("Monza ha perso il 10,56%.");
        String out = esegui("19\n1\nn\nQuanto ha perso Monza a novembre?\n\n0\n", db, llm, folder);
        assertTrue(out.contains("Monza ha perso il 10,56%."), out);
        String toolResult = llm.requests.get(1).get(3).path("content").asText();
        assertTrue(toolResult.contains("\"change_pct\":-10.56"), toolResult);
        assertTrue(toolResult.contains("\"rank\":1"), toolResult);
    }

    @Test
    void listStoresComesFromTheData() {
        FakeToolLlm llm = new FakeToolLlm().call("c1", "list_stores", "{}").text("ok");
        esegui("19\n1\nn\nQuali negozi?\n\n0\n", db, llm, folder);
        String toolResult = llm.requests.get(1).get(3).path("content").asText();
        assertTrue(toolResult.contains("Monza"), toolResult);
        assertTrue(toolResult.contains("Seregno"), toolResult);
    }

    @Test
    void marginByCategoryReturnsEveryCategoryForNovember() {
        FakeToolLlm llm = new FakeToolLlm()
                .call("c1", "margin_by_category", "{\"from\":\"2026-11-01\",\"to\":\"2026-11-30\"}").text("ok");
        esegui("19\n1\nn\nMargini?\n\n0\n", db, llm, folder);
        String toolResult = llm.requests.get(1).get(3).path("content").asText();
        assertTrue(toolResult.contains("\"category\":\"accessori\""), toolResult);
        assertTrue(toolResult.contains("\"margin_pct\""), toolResult);
    }

    @Test
    void longTermMemoryIsWrittenWithTheOwnerConnection() throws Exception {
        FakeToolLlm llm = new FakeToolLlm()
                .call("c1", "remember", "{\"key\":\"formato_report\",\"value\":\"per categoria\"}")
                .text("Ricordato.");
        long before = count(db, "agent_memory");
        esegui("19\n1\ns\nRicorda che preferisco i report per categoria\n\n0\n", db, llm, folder);
        assertEquals(before + 1, count(db, "agent_memory"));
        assertTrue(llm.requests.get(1).get(3).path("content").asText().contains("salvato"));
    }
}
