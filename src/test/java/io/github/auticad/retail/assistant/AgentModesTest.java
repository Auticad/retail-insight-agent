package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.JsonActionAgent;
import io.github.auticad.retail.agent.ReactAgent;
import io.github.auticad.retail.ai.FakeLlm;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentModesTest {

    @Test
    void eachModeBuildsItsAgent() {
        FakeToolLlm tool = new FakeToolLlm();
        FakeLlm json = new FakeLlm();
        assertInstanceOf(Agent.class, AgentModes.create("tools", tool, json, List.of(), "p", 3, null));
        assertInstanceOf(ReactAgent.class, AgentModes.create("react", tool, json, List.of(), "p", 3, null));
        assertInstanceOf(JsonActionAgent.class, AgentModes.create("json", tool, json, List.of(), "p", 3, null));
    }

    @Test
    void anUnknownModeListsTheValidOnes() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentModes.create("magia", new FakeToolLlm(), new FakeLlm(), List.of(), "p", 3, null));
        assertTrue(e.getMessage().contains("tools, react, json"));
    }
}
