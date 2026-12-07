package io.github.auticad.retail.tools;

import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.agent.ToolsNotSupportedException;
import io.github.auticad.retail.ai.LlmException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolSupportCheckTest {

    @Test
    void aModelThatCallsTheToolSupportsToolCalling() {
        String line = ToolSupportCheck.check("llama3.2:latest", new FakeToolLlm().call("c1", "current_time", "{}"));
        assertEquals("llama3.2:latest: SUPPORTA il tool calling (ha chiesto current_time con argomenti {})", line);
    }

    @Test
    void aModelThatRepliesWithTextIsWeak() {
        String line = ToolSupportCheck.check("m", new FakeToolLlm().text("Sono le 10"));
        assertTrue(line.contains("supporto debole"), line);
        assertTrue(line.contains("Sono le 10"), line);
    }

    @Test
    void aModelWithoutSupportIsSaidSo() {
        ToolLlm refuses = (messages, tools, stop) -> {
            throw new ToolsNotSupportedException("gemma3:1b", "x");
        };
        String line = ToolSupportCheck.check("gemma3:1b", refuses);
        assertEquals("gemma3:1b: NON supporta il tool calling (il servizio lo dichiara). Usa le modalità ReAct o azioni JSON.", line);
    }

    @Test
    void otherErrorsAreReportedWithoutThrowing() {
        ToolLlm down = (messages, tools, stop) -> {
            throw new LlmException("errore di rete", LlmException.NETWORK, null);
        };
        assertTrue(ToolSupportCheck.check("m", down).contains("prova non riuscita: errore di rete"));
    }
}
