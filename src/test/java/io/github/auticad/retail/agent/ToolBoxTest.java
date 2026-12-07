package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ToolBoxTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Tool sum = Tool.of("sum", "Somma due interi",
            JsonSchema.object().integer("a", "primo", 0, 100, true).integer("b", "secondo", 0, 100, true).build(),
            args -> Map.of("total", Args.integer(args, "a", 0, 100, 0) + Args.integer(args, "b", 0, 100, 0),
                    "day", LocalDate.of(2026, 11, 30)));
    private final Tool boom = Tool.of("boom", "Fallisce", JsonSchema.object().build(), args -> {
        throw new IllegalStateException("password=segreta nel dettaglio interno");
    });
    private final ToolBox box = new ToolBox(List.of(sum, boom));

    @Test
    void successfulResultIsJsonWithDatesAsText() throws Exception {
        ToolBox.Outcome o = box.execute("sum", "{\"a\": 2, \"b\": 3}");
        assertFalse(o.failed());
        JsonNode json = JSON.readTree(o.content());
        assertEquals(5, json.path("total").asInt());
        assertEquals("2026-11-30", json.path("day").asText());
    }

    @Test
    void unknownToolListsTheAvailableOnes() {
        ToolBox.Outcome o = box.execute("nope", "{}");
        assertTrue(o.failed());
        assertTrue(o.content().contains("strumento sconosciuto: nope"), o.content());
        assertTrue(o.content().contains("sum, boom"), o.content());
    }

    @Test
    void malformedAndNonObjectArgumentsAreErrorsForTheModel() {
        assertTrue(box.execute("sum", "{a: 2").content().contains("non sono JSON valido"));
        assertTrue(box.execute("sum", "[1,2]").content().contains("devono essere un oggetto"));
    }

    @Test
    void emptyArgumentsAreAnEmptyObject() {
        assertTrue(box.execute("boom", "").failed());              // gli argomenti vuoti arrivano allo strumento come {}
        assertFalse(box.execute("sum", "  ").failed());            // a e b mancanti usano il valore predefinito 0
    }

    @Test
    void invalidArgumentsGiveTheValidationMessage() {
        ToolBox.Outcome o = box.execute("sum", "{\"a\": 500, \"b\": 1}");
        assertTrue(o.failed());
        assertTrue(o.content().contains("fuori intervallo"), o.content());
    }

    @Test
    void internalErrorsDoNotLeakDetailsToTheModel() {
        ToolBox.Outcome o = box.execute("boom", "{}");
        assertTrue(o.failed());
        assertFalse(o.content().contains("segreta"), o.content());
        assertTrue(o.detail().contains("IllegalStateException"), o.detail());
    }

    @Test
    void oversizedResultsAreReplacedByAPreview() throws Exception {
        ToolBox big = new ToolBox(List.of(Tool.of("big", "Molti dati", JsonSchema.object().build(),
                args -> "x".repeat(ToolBox.MAX_RESULT_CHARS * 2))));
        String content = big.execute("big", "{}").content();
        assertTrue(content.length() < ToolBox.MAX_RESULT_CHARS);
        JsonNode json = JSON.readTree(content);           // resta JSON valido
        assertTrue(json.path("troncato").asBoolean());
        assertTrue(json.path("avviso").asText().contains("restringi"));
    }

    @Test
    void duplicatedToolNamesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ToolBox(List.of(sum, sum)));
    }
}
