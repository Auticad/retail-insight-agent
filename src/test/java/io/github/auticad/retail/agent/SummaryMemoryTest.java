package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.LlmException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SummaryMemoryTest {

    @Test
    void twelveMessagesWithKeepLastFourCompressOnceAtTheNinth() {
        FakeLlm llm = new FakeLlm("1) Monza -10,61%");
        SummaryMemory memory = new SummaryMemory(llm, 2);           // 2 scambi = 4 messaggi interi tenuti
        for (int i = 1; i <= 6; i++) {                              // 6 scambi = 12 messaggi
            memory.remember("domanda " + i, "risposta " + i);
        }
        assertEquals(1, memory.summaryCount());
        assertEquals(1, llm.calls());
        assertEquals("1) Monza -10,61%", memory.summary());
        List<ChatMessage> h = memory.history();
        assertEquals("system", h.get(0).role());
        assertTrue(h.get(0).content().contains("Monza -10,61%"));
        assertEquals(1 + 2 * 3, h.size(), "riassunto + 3 scambi recenti: il quinto e il sesto, più il quarto non ancora compresso");
    }

    @Test
    void thePromptKeepsNumbersAndSendsTheOldExchanges() {
        FakeLlm llm = new FakeLlm("riassunto");
        SummaryMemory memory = new SummaryMemory(llm, 1);
        memory.remember("q1", "a1");
        memory.remember("q2", "a2");
        memory.remember("q3", "a3");                                // 3 > 1*2: comprime q1 e q2
        List<ChatMessage> request = llm.requests.get(0);
        assertTrue(request.get(0).content().contains("conservando numeri"), request.get(0).content());
        String body = request.get(1).content();
        assertTrue(body.contains("Utente: q1") && body.contains("Assistente: a2"), body);
        assertFalse(body.contains("q3"), "lo scambio più recente non si comprime");
    }

    @Test
    void theOldSummaryFeedsTheNextOne() {
        FakeLlm llm = new FakeLlm("primo riassunto", "secondo riassunto");
        SummaryMemory memory = new SummaryMemory(llm, 1);
        for (int i = 1; i <= 5; i++) {
            memory.remember("q" + i, "a" + i);
        }
        assertEquals(2, memory.summaryCount());
        assertTrue(llm.requests.get(1).get(1).content().contains("primo riassunto"));
        assertEquals("secondo riassunto", memory.summary());
    }

    @Test
    void aFailingModelLosesNothing() {
        LlmClient broken = messages -> {
            throw new LlmException("HTTP 500", 500, null);
        };
        SummaryMemory memory = new SummaryMemory(broken, 1);
        memory.remember("q1", "a1");
        memory.remember("q2", "a2");
        assertThrows(LlmException.class, () -> memory.remember("q3", "a3"));
        assertEquals("", memory.summary());
        assertEquals(6, memory.history().size(), "gli scambi non compressi sono ancora tutti lì");
    }

    @Test
    void noSummaryMeansNoSystemMessage() {
        SummaryMemory memory = new SummaryMemory(new FakeLlm(), 2);
        memory.remember("q", "a");
        assertEquals("user", memory.history().get(0).role());
    }
}
