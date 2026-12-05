package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EvalHarnessTest {

    private static EvalHarness.Case expects(String id, String answer) {
        return new EvalHarness.Case(id, "s", id, answer::equals);
    }

    @Test
    void measuresAccuracyAndTokens() {
        var results = EvalHarness.run(new FakeLlm("si", "no"), List.of(expects("a", "si"), expects("b", "si")));
        var s = EvalHarness.summarize("m", results);
        assertEquals(0.5, s.accuracy());
        assertEquals(100.0, s.avgInTok());
        assertEquals(50, s.p95ms());
        assertEquals(0, s.errors());
    }

    @Test
    void failedCallsCountAsWrongButStayOutOfTheTimings() {
        LlmClient flaky = messages -> {
            if (messages.get(1).content().equals("a")) {
                throw new LlmException("giù", 500, null);
            }
            return new LlmClient.Reply("si", "stop", 10, 2, 800);
        };
        var s = EvalHarness.summarize("m", EvalHarness.run(flaky, List.of(expects("a", "si"), expects("b", "si"))));
        assertEquals(1, s.errors());
        assertEquals(0.5, s.accuracy());
        assertEquals(800, s.p50ms());
    }

    @Test
    void percentileUsesTheNearestRank() {
        List<Long> values = new ArrayList<>();
        for (long i = 1; i <= 20; i++) {
            values.add(i);
        }
        assertEquals(10, EvalHarness.percentile(values, 50));
        assertEquals(19, EvalHarness.percentile(values, 95));
        assertEquals(0, EvalHarness.percentile(List.of(), 95));
    }
}
