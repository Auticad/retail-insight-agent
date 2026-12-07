package io.github.auticad.retail.agent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolTest {

    @Test
    void aToolNeedsAValidNameAndADescription() {
        var schema = JsonSchema.object().build();
        assertThrows(IllegalArgumentException.class, () -> Tool.of("Nome Con Spazi", "descrizione", schema, a -> "x"));
        assertThrows(IllegalArgumentException.class, () -> Tool.of("ok", " ", schema, a -> "x"));
        assertThrows(NullPointerException.class, () -> Tool.of("ok", "d", null, a -> "x"));
        assertEquals("ok", Tool.of("ok", "d", schema, a -> "x").name());
    }

    @Test
    void executeRunsTheFunctionWithTheArguments() throws Exception {
        Tool t = Tool.of("echo", "Restituisce il parametro", JsonSchema.object().string("v", "valore", true).build(),
                args -> args.path("v").asText());
        var args = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("v", "ciao");
        assertEquals("ciao", t.execute(args));
    }
}
