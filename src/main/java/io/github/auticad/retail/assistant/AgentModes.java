package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.agent.AgentStep;
import io.github.auticad.retail.agent.JsonActionAgent;
import io.github.auticad.retail.agent.ReactAgent;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.ai.LlmClient;

import java.util.List;
import java.util.function.Consumer;

/** Le tre modalità dell'agente dietro lo stesso nome: tools (nativa), react (testuale), json (azioni JSON). */
public final class AgentModes {

    public static final List<String> ALL = List.of("tools", "react", "json");

    private AgentModes() {
    }

    public static AgentRunner create(String mode, ToolLlm toolLlm, LlmClient jsonLlm, List<Tool> tools, String prompt,
                                     int maxSteps, Consumer<AgentStep> observer) {
        return switch (mode) {
            case "tools" -> new Agent(toolLlm, tools, prompt, maxSteps, observer);
            case "react" -> new ReactAgent(toolLlm, tools, prompt, maxSteps, observer);
            case "json" -> new JsonActionAgent(jsonLlm, tools, prompt, maxSteps, observer);
            default -> throw new IllegalArgumentException("modalità sconosciuta: " + mode + " (usa " + String.join(", ", ALL) + ")");
        };
    }
}
