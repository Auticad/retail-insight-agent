package io.github.auticad.retail;

import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.agent.ToolsNotSupportedException;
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

/** La voce 19 del menu con modelli finti e senza database (spento: gli strumenti restituiscono errori). */
class AppAgentTest {

    private static final Db DB_SPENTO = new Db("jdbc:postgresql://127.0.0.1:1/retail", "u", "p");

    @TempDir
    Path folder;

    private String esegui(String input, Supplier<ToolLlm> conStrumenti, Supplier<LlmClient> semplice) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ConsoleIO io = new ConsoleIO(new Scanner(input), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        new App(io, LocalDate.of(2026, 12, 7), Path.of("data", "sales.csv"), DB_SPENTO, WeatherClient.openMeteo(),
                semplice, folder.resolve("output"),
                new App.ConfigurazioneAgente(conStrumenti, DB_SPENTO, folder.resolve("logs"))).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void menuListsTheAgentEntry() {
        String out = esegui("0\n", FakeToolLlm::new, FakeLlm::new);
        assertTrue(out.contains("19) Chiedi all'agente"), out);
    }

    @Test
    void nativeToolCallingShowsTheTraceTheAnswerAndTheCosts() throws Exception {
        FakeToolLlm llm = new FakeToolLlm().call("c1", "list_stores", "{}").text("Non riesco a leggere i dati: il database è spento.");
        String out = esegui("19\n1\nn\nQuali sono i negozi?\n\n0\n", () -> llm, FakeLlm::new);
        assertTrue(out.contains("· 1 strumento list_stores: {}"), out);
        assertTrue(out.contains("· 1 errore list_stores:"), out);
        assertTrue(out.contains("Non riesco a leggere i dati: il database è spento."), out);
        assertTrue(out.contains("[tool calling: 2 chiamate al modello, 1 strumenti, 200 token in ingresso e 40 in uscita]"), out);
        assertTrue(out.contains("Arrivederci."), "una domanda vuota riporta al menu");
        // il prompt di sistema contiene la data di oggi e il periodo dei dati
        assertTrue(llm.requests.get(0).get(0).path("content").asText().contains("Oggi è 7 dicembre 2026"));
        String log = Files.readString(folder.resolve("logs").resolve(Files.list(folder.resolve("logs")).findFirst().orElseThrow().getFileName()));
        assertTrue(log.contains("| tool calling |") && log.contains("domanda: Quali sono i negozi?"), log);
    }

    @Test
    void aModelWithoutToolSupportGetsAClearMessageAndTheMenuContinues() {
        ToolLlm unsupported = (messages, tools, stop) -> {
            throw new ToolsNotSupportedException("gemma3:1b", "does not support tools");
        };
        String out = esegui("19\n1\nn\nciao\n0\n", () -> unsupported, FakeLlm::new);
        assertTrue(out.contains("il modello gemma3:1b non supporta il tool calling nativo"), out);
        assertTrue(out.contains("ReAct"), out);
        assertTrue(out.contains("Arrivederci."), out);
    }

    @Test
    void anOtherModelErrorKeepsTheConversationOpen() {
        FakeToolLlm llm = new FakeToolLlm().then(m -> {
            throw new LlmException("HTTP 500 - errore del servizio", 500, null);
        }).text("Ora funziona.");
        String out = esegui("19\n1\nn\nprima\nseconda\n\n0\n", () -> llm, FakeLlm::new);
        assertTrue(out.contains("Modello linguistico non disponibile: HTTP 500"), out);
        assertTrue(out.contains("Ora funziona."), out);
    }

    @Test
    void reactModeWorksWithAnyModelAndUsesTheStopSequence() {
        FakeToolLlm llm = new FakeToolLlm().text("Thought: guardo\nAction: list_stores\nAction Input: {}").text("Final Answer: Non posso leggere i dati.");
        String out = esegui("19\n2\nn\nQuali negozi?\n\n0\n", () -> llm, FakeLlm::new);
        assertTrue(out.contains("Non posso leggere i dati."), out);
        assertTrue(out.contains("[react: 2 chiamate"), out);
        assertEquals(java.util.List.of("Observation:"), llm.stops.get(0));
    }

    @Test
    void jsonActionModeUsesTheSimpleClient() {
        FakeLlm llm = new FakeLlm("{\"action\":\"final\",\"answer\":\"Risposta JSON.\"}");
        String out = esegui("19\n3\nn\nciao\n\n0\n", FakeToolLlm::new, () -> llm);
        assertTrue(out.contains("Risposta JSON."), out);
        assertTrue(out.contains("[azioni json: 1 chiamate"), out);
    }

    @Test
    void theSecondQuestionSeesTheFirstOne() {
        FakeToolLlm llm = new FakeToolLlm().text("Monza ha perso.").text("Seregno cresce.");
        esegui("19\n1\nn\nQuanto ha perso Monza?\nE Seregno?\n\n0\n", () -> llm, FakeLlm::new);
        var second = llm.requests.get(1);
        assertEquals(4, second.size());
        assertEquals("Quanto ha perso Monza?", second.get(1).path("content").asText());
        assertEquals("Monza ha perso.", second.get(2).path("content").asText());
    }

    @Test
    void longTermMemoryAddsTheRememberAndRecallTools() {
        FakeToolLlm llm = new FakeToolLlm().text("ok");
        esegui("19\n1\ns\nciao\n\n0\n", () -> llm, FakeLlm::new);
        assertTrue(llm.offeredTools.get(0).containsAll(java.util.List.of("remember", "recall", "list_stores")), llm.offeredTools.toString());
        assertTrue(llm.requests.get(0).get(0).path("content").asText().contains("chiama recall"));
    }

    @Test
    void withoutLongTermMemoryTheToolsAreNotOffered() {
        FakeToolLlm llm = new FakeToolLlm().text("ok");
        esegui("19\n1\nn\nciao\n\n0\n", () -> llm, FakeLlm::new);
        assertFalse(llm.offeredTools.get(0).contains("remember"));
    }

    @Test
    void endOfInputInsideTheConversationEndsTheProgramCleanly() {
        String out = esegui("19\n1\nn\n", FakeToolLlm::new, FakeLlm::new);
        assertTrue(out.contains("Input terminato."), out);
    }
}
