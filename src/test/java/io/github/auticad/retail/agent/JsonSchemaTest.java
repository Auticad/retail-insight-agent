package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonSchemaTest {

    @Test
    void buildsAnObjectSchemaWithRequiredFieldsAndNoExtraProperties() {
        ObjectNode schema = JsonSchema.object()
                .date("from", "Inizio", true)
                .integer("limit", "Quanti", 1, 20, false)
                .enumeration("metric", "Metrica", List.of("fatturato", "margine"), false)
                .build();
        assertEquals("object", schema.path("type").asText());
        assertEquals(1, schema.path("required").size());
        assertEquals("from", schema.path("required").get(0).asText());
        assertFalse(schema.path("additionalProperties").asBoolean(true));
        assertEquals("date", schema.path("properties").path("from").path("format").asText());
        assertTrue(schema.path("properties").path("from").path("description").asText().contains("AAAA-MM-GG"));
        assertEquals(20, schema.path("properties").path("limit").path("maximum").asInt());
        assertEquals("margine", schema.path("properties").path("metric").path("enum").get(1).asText());
    }

    @Test
    void anEmptySchemaIsAValidObjectWithoutParameters() {
        ObjectNode schema = JsonSchema.object().build();
        assertEquals(0, schema.path("properties").size());
        assertEquals(0, schema.path("required").size());
    }

    @Test
    void aDuplicatedParameterIsRejected() {
        JsonSchema schema = JsonSchema.object().string("a", "x", true);
        assertThrows(IllegalArgumentException.class, () -> schema.string("a", "y", false));
    }

    @Test
    void buildReturnsAnIndependentCopy() {
        JsonSchema builder = JsonSchema.object().string("a", "x", true);
        ObjectNode first = builder.build();
        builder.string("b", "y", false);
        assertEquals(1, first.path("properties").size());
        assertEquals(2, builder.build().path("properties").size());
    }
}
