package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;

import java.util.List;

/** Qualsiasi agente che sa rispondere a una domanda, con o senza i turni precedenti della conversazione. */
public interface AgentRunner {

    AgentResult run(String question, List<ChatMessage> history);

    default AgentResult run(String question) {
        return run(question, List.of());
    }
}
