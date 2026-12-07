package io.github.auticad.retail.assistant;

import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.ai.LlmException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RouterTest {

    @Test
    void aValidAnswerIsTheChosenRoute() {
        FakeLlm llm = new FakeLlm("{\"route\":\"POLICY\"}");
        Router.Decision d = new Router(llm).classify("Entro quanti giorni si può rendere un capo?");
        assertEquals(Route.POLICY, d.route());
        assertFalse(d.fallback());
        assertEquals(100, d.inputTokens());
        assertTrue(llm.lastUserMessage().contains("rendere un capo"));
    }

    @Test
    void theSystemPromptNamesTheFourRoutesAndGivesExamples() {
        FakeLlm llm = new FakeLlm("{\"route\":\"DATA\"}");
        new Router(llm).classify("Quanto ha fatturato Desio?");
        String system = llm.requests.get(0).get(0).content();
        for (Route r : Route.values()) {
            assertTrue(system.contains(r.name()), r.name());
        }
        assertTrue(system.contains("Esempi"));
    }

    @Test
    void markdownFencesAndLowerCaseAreTolerated() {
        assertEquals(Route.BOTH, new Router(new FakeLlm("```json\n{\"route\":\"both\"}\n```")).classify("q").route());
    }

    @Test
    void anUnusableAnswerFallsBackToBothAndSaysSo() {
        for (String bad : new String[]{"non so", "{\"route\":\"FORSE\"}", "{\"altro\":1}", "{\"route\":\"DATA\"} e poi un commento", "[]", ""}) {
            Router.Decision d = new Router(new FakeLlm(bad)).classify("q");
            assertEquals(Route.BOTH, d.route(), bad);
            assertTrue(d.fallback(), bad);
        }
    }

    @Test
    void anUnreachableModelFallsBackToBoth() {
        Router router = new Router(messages -> {
            throw new LlmException("servizio spento", LlmException.NETWORK, null);
        });
        Router.Decision d = router.classify("q");
        assertEquals(Route.BOTH, d.route());
        assertTrue(d.fallback());
        assertTrue(d.detail().contains("servizio spento"));
    }
}
