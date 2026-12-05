package io.github.auticad.retail.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommentKpiTest {

    static final String OK = "{\"sintesi\":\"Calo diffuso.\",\"tendenza\":\"calo\",\"daVerificare\":[\"Monza\"]}";

    @Test
    void aValidAnswerNeedsOneCall() {
        FakeLlm llm = new FakeLlm(OK);
        KpiComment c = CommentKpi.comment(llm, "tabella");
        assertEquals("calo", c.tendenza());
        assertEquals(List.of("Monza"), c.daVerificare());
        assertEquals(1, llm.calls());
        assertEquals("<kpi>\ntabella\n</kpi>", llm.lastUserMessage());
    }

    @Test
    void aMarkdownFenceIsRemoved() {
        FakeLlm llm = new FakeLlm("```json\n" + OK + "\n```");
        assertEquals("calo", CommentKpi.comment(llm, "x").tendenza());
        assertEquals(1, llm.calls());
    }

    @Test
    void anInvalidAnswerIsAskedAgainWithTheReason() {
        FakeLlm llm = new FakeLlm("Ecco il commento: calo.", OK);
        assertEquals("calo", CommentKpi.comment(llm, "x").tendenza());
        assertEquals(2, llm.calls());
        assertTrue(llm.lastUserMessage().contains("JSON non valido"), llm.lastUserMessage());
        assertEquals("assistant", llm.requests.get(1).get(2).role());
    }

    @Test
    void twoInvalidAnswersFail() {
        FakeLlm llm = new FakeLlm("no", "ancora no");
        assertThrows(IllegalArgumentException.class, () -> CommentKpi.comment(llm, "x"));
        assertEquals(2, llm.calls());
    }

    @Test
    void aTruncatedAnswerIsNotAccepted() {
        FakeLlm llm = new FakeLlm().then(OK, "length").then(OK, "stop");
        CommentKpi.comment(llm, "x");
        assertEquals(2, llm.calls());
        assertTrue(llm.lastUserMessage().contains("troncata"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "[]", "",
            "{\"tendenza\":\"calo\"}",
            "{\"sintesi\":\"  \",\"tendenza\":\"calo\"}",
            "{\"sintesi\":\"x\"}",
            "{\"sintesi\":\"x\",\"tendenza\":null}",
            "{\"sintesi\":\"x\",\"tendenza\":\"boom\"}",
            "{\"sintesi\":\"x\",\"tendenza\":\"calo\",\"daVerificare\":\"Monza\"}",
            "{\"sintesi\":\"x\",\"tendenza\":\"calo\"} e questo è tutto"})
    void malformedCommentsAreRejectedWithoutOtherExceptions(String json) {
        assertThrows(IllegalArgumentException.class, () -> KpiComment.parse(json));
    }

    @Test
    void theListToCheckIsCleanedAndLimited() {
        KpiComment c = KpiComment.parse(
                "{\"sintesi\":\"x\",\"tendenza\":\"Calo\",\"daVerificare\":[null,\"\",\"a\",\"b\",\"c\"],\"altro\":1}");
        assertEquals("calo", c.tendenza());
        assertEquals(List.of("a", "b"), c.daVerificare());
        assertTrue(KpiComment.parse("{\"sintesi\":\"x\",\"tendenza\":\"stabile\",\"daVerificare\":null}")
                .daVerificare().isEmpty());
    }
}
