package io.github.auticad.retail.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TraceLogTest {

    @TempDir
    Path folder;

    private final AgentResult result = new AgentResult("Monza -10,61%.",
            List.of(new AgentStep(1, "strumento", "month_over_month", "{\"month\":\"2026-11\"}"), new AgentStep(2, "modello", "", "Monza -10,61%.")),
            2, 300, 40, true);

    @Test
    void writesOneFilePerDayAndAppends() throws IOException {
        TraceLog log = new TraceLog(folder.resolve("logs"), () -> LocalDateTime.of(2026, 12, 7, 11, 30));
        Path file = log.append("tool calling", "llama3.2", "Quanto ha perso Monza?", result);
        log.append("react", "gemma3:1b", "Altra domanda\ncon a capo", result);
        assertEquals("agent-2026-12-07.log", file.getFileName().toString());
        String text = Files.readString(file);
        assertTrue(text.contains("2026-12-07T11:30:00 | tool calling | llama3.2"), text);
        assertTrue(text.contains("domanda: Quanto ha perso Monza?"), text);
        assertTrue(text.contains("1 strumento month_over_month: {\"month\":\"2026-11\"}"), text);
        assertTrue(text.contains("esito: completo | giri 2 | strumenti 1 | token 300/40"), text);
        assertTrue(text.contains("domanda: Altra domanda con a capo"), "una domanda occupa una riga");
        assertEquals(2, text.split("risposta: ", -1).length - 1);
    }

    @Test
    void aFailingWriteDoesNotThrow() throws IOException {
        Path notAFolder = Files.writeString(folder.resolve("file.txt"), "x");
        assertNull(new TraceLog(notAFolder).append("m", "x", "q", result));
    }

    @Test
    void anIncompleteResultIsMarked() throws IOException {
        AgentResult bad = new AgentResult("scuse", List.of(), 8, 0, 0, false);
        Path file = new TraceLog(folder).append("m", "x", "q", bad);
        assertTrue(Files.readString(file).contains("INCOMPLETO"));
    }
}
