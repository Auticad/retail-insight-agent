package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolBox;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentAsToolTest {

    private static Agent specialist(String answer) {
        return new Agent(new FakeToolLlm().text(answer), List.of(), "prompt", 3, null);
    }

    @Test
    void theSpecialistAnswersThroughTheTool() throws Exception {
        Tool tool = AgentAsTool.of("ask_policy_agent", "Regole aziendali", specialist("Entro 30 giorni [policy-resi.md]."));
        Object result = tool.execute(new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"question\":\"entro quanti giorni?\"}"));
        assertTrue(result.toString().contains("Entro 30 giorni"), result.toString());
        assertEquals("ask_policy_agent", tool.name());
        assertTrue(tool.parameters().toString().contains("question"));
    }

    @Test
    void anEmptyOrOversizedQuestionIsRejectedWithAClearMessage() throws Exception {
        Tool tool = AgentAsTool.of("ask", "d", specialist("x"));
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class, () -> tool.execute(mapper.readTree("{\"question\":\"  \"}")));
        assertTrue(empty.getMessage().contains("question"));
        IllegalArgumentException big = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(mapper.readTree("{\"question\":\"" + "a".repeat(501) + "\"}")));
        assertTrue(big.getMessage().contains("troppo lunga"));
    }

    @Test
    void anIncompleteSpecialistIsFlaggedToTheCaller() throws Exception {
        Agent endless = new Agent(new FakeToolLlm().call("c1", "x", "{}").call("c2", "x", "{}"), List.of(), "p", 2, null);
        Tool tool = AgentAsTool.of("ask", "d", endless);
        Object result = tool.execute(new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"question\":\"domanda\"}"));
        assertTrue(result.toString().contains("note"), result.toString());
    }

    @Test
    void aToolBoxCanRunItLikeAnyOtherTool() {
        ToolBox box = new ToolBox(List.of(AgentAsTool.of("ask", "d", specialist("ok"))));
        ToolBox.Outcome o = box.execute("ask", "{\"question\":\"ciao\"}");
        assertFalse(o.failed(), o.content());
        assertTrue(o.content().contains("ok"));
    }
}
