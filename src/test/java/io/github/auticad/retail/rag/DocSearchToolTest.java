package io.github.auticad.retail.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolBox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DocSearchToolTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private ToolBox box;

    @BeforeEach
    void setUp() throws Exception {
        RagService rag = new RagService(new FakeEmbeddings(), new InMemoryVectorStore(), new Chunker(), 0.2);
        rag.indexDirectory(Path.of("docs/company"));
        box = new ToolBox(List.of(DocSearchTool.of(rag, 3)));
    }

    @Test
    void returnsSourcesAndTextOfTheBestPassages() throws Exception {
        ToolBox.Outcome out = box.execute("search_company_docs", "{\"query\":\"rendere un capo a prezzo pieno entro quanti giorni\"}");
        assertFalse(out.failed());
        JsonNode first = mapper.readTree(out.content()).path("results").get(0);
        assertEquals("policy-resi.md", first.path("source").asText());
        assertTrue(first.path("text").asText().contains("30 giorni"));
        assertTrue(first.path("score").asDouble() > 0.2);
    }

    @Test
    void anotherNameForTheQueryFieldIsAcceptedButAnEmptyObjectIsExplained() {
        assertFalse(box.execute("search_company_docs", "{\"question\":\"rendere un capo a prezzo pieno\"}").failed());
        ToolBox.Outcome none = box.execute("search_company_docs", "{\"altro\":\"x\"}");
        assertTrue(none.failed());
        assertTrue(none.content().contains("ho ricevuto"));
        assertTrue(none.content().contains("altro"));
    }

    @Test
    void whenNothingIsRelevantTheModelIsToldNotToAnswerFromMemory() throws Exception {
        ToolBox.Outcome out = box.execute("search_company_docs", "{\"query\":\"ricetta carbonara guanciale pecorino\"}");
        JsonNode json = mapper.readTree(out.content());
        assertEquals(0, json.path("results").size());
        assertTrue(json.path("note").asText().contains("non rispondere a memoria"));
    }

    @Test
    void anEmptyOrHugeQueryIsAnErrorTheModelCanFix() {
        ToolBox.Outcome empty = box.execute("search_company_docs", "{\"query\":\"  \"}");
        assertTrue(empty.failed());
        assertTrue(empty.content().contains("query"));
        ToolBox.Outcome huge = box.execute("search_company_docs", "{\"query\":\"" + "a".repeat(400) + "\"}");
        assertTrue(huge.failed());
        assertTrue(box.execute("search_company_docs", "{}").failed());
    }

    @Test
    void theToolDescriptionTellsWhatItIsNotFor() {
        Tool t = box.tools().get(0);
        assertEquals("search_company_docs", t.name());
        assertTrue(t.description().contains("Non contiene cifre di vendita"));
        assertEquals("query", t.parameters().path("required").get(0).asText());
    }
}
