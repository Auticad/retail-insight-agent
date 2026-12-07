package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.FakeRetailDataAccess;
import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.RetailTools;
import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.rag.Chunker;
import io.github.auticad.retail.rag.DocSearchTool;
import io.github.auticad.retail.rag.FakeEmbeddings;
import io.github.auticad.retail.rag.InMemoryVectorStore;
import io.github.auticad.retail.rag.RagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** L'assistente intero con modelli finti: router, due agenti veri con strumenti veri (dati finti, documenti veri), controllo dei numeri. */
class InsightAssistantTest {

    private static final String DATA_CALL = "{\"month\":\"2026-11\",\"store_id\":\"S1\"}";
    private static final String DOC_CALL = "{\"query\":\"rendere un capo a prezzo pieno entro quanti giorni\"}";

    private final FakeToolLlm dataLlm = new FakeToolLlm();
    private final FakeToolLlm policyLlm = new FakeToolLlm();
    private final Evidence evidence = new Evidence();
    private RagService rag;

    @BeforeEach
    void index() throws Exception {
        rag = new RagService(new FakeEmbeddings(), new InMemoryVectorStore(), new Chunker(), 0.2);
        rag.indexDirectory(Path.of("docs/company"));
    }

    private InsightAssistant assistant(FakeLlm router, io.github.auticad.retail.ai.LlmClient writer) {
        var dataTools = evidence.wrap(new RetailTools(FakeRetailDataAccess.create()).all());
        var docTools = evidence.wrap(List.of(DocSearchTool.of(rag, 3)));
        return new InsightAssistant(new Router(router), new Agent(dataLlm, dataTools, "dati", 4, null),
                new Agent(policyLlm, docTools, "documenti", 4, null), writer, evidence);
    }

    private static io.github.auticad.retail.ai.LlmClient unreachableWriter() {
        return messages -> {
            throw new LlmException("servizio spento", LlmException.NETWORK, null);
        };
    }

    @Test
    void outOfScopeQuestionsAreRefusedWithoutTouchingAgentsOrWriter() {
        Answer a = assistant(new FakeLlm("{\"route\":\"OUT_OF_SCOPE\"}"), unreachableWriter()).ask("Che tempo fa domani?");
        assertEquals(Route.OUT_OF_SCOPE, a.route());
        assertEquals(InsightAssistant.OUT_OF_SCOPE_TEXT, a.text());
        assertEquals(0, dataLlm.calls());
        assertEquals(0, policyLlm.calls());
        assertEquals(1, a.modelCalls());
        assertEquals(0, a.toolCalls());
        assertTrue(a.verified());
        assertTrue(a.complete());
    }

    @Test
    void aDataQuestionGoesOnlyToTheDataAgent() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 10,61% a novembre: 78.659,12 euro.");
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), unreachableWriter()).ask("Quanto ha perso Monza a novembre?");
        assertEquals(Route.DATA, a.route());
        assertEquals(0, policyLlm.calls());
        assertEquals(3, a.modelCalls(), "router + due giri dell'agente");
        assertEquals(1, a.toolCalls());
        assertTrue(a.verified(), a.unsupportedNumbers().toString());
        assertEquals(0, a.revisions());
        assertTrue(a.sources().isEmpty());
    }

    @Test
    void aPolicyQuestionGoesOnlyToTheDocumentAgentAndCitesTheSource() {
        policyLlm.call("c1", "search_company_docs", DOC_CALL).text("Entro 30 giorni dall'acquisto [policy-resi.md].");
        Answer a = assistant(new FakeLlm("{\"route\":\"POLICY\"}"), unreachableWriter()).ask("Entro quanti giorni si può rendere un capo?");
        assertEquals(Route.POLICY, a.route());
        assertEquals(0, dataLlm.calls());
        assertEquals(List.of("policy-resi.md"), a.sources(), "citato e letto");
        assertTrue(a.verified(), a.unsupportedNumbers().toString());
    }

    @Test
    void aSourceThatWasNeverReadIsAFabricatedCitation() {
        policyLlm.call("c1", "search_company_docs", DOC_CALL).text("Entro 30 giorni [regolamento-segreto.md].");
        FakeLlm writer = new FakeLlm("Entro 30 giorni [policy-resi.md].");
        Answer a = assistant(new FakeLlm("{\"route\":\"POLICY\"}"), writer).ask("Entro quanti giorni si può rendere un capo?");
        assertEquals(1, a.revisions());
        assertTrue(writer.lastUserMessage().contains("regolamento-segreto.md"));
        assertEquals(List.of("policy-resi.md"), a.sources());
        assertTrue(a.verified());
    }

    @Test
    void aFabricatedCitationThatSurvivesTheRevisionMakesTheAnswerNotVerified() {
        policyLlm.call("c1", "search_company_docs", DOC_CALL).text("Entro 30 giorni [regolamento-segreto.md].");
        FakeLlm writer = new FakeLlm("Vale [regolamento-segreto.md].");
        Answer a = assistant(new FakeLlm("{\"route\":\"POLICY\"}"), writer).ask("Entro quanti giorni si può rendere un capo?");
        assertEquals(List.of("regolamento-segreto.md"), a.unknownCitations());
        assertFalse(a.verified());
    }

    @Test
    void aBothQuestionRunsTwoAgentsAndComposesWithTheWriter() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 10,61%.");
        policyLlm.call("c2", "search_company_docs", DOC_CALL).text("Un capo a prezzo pieno si rende entro 30 giorni [policy-resi.md].");
        FakeLlm writer = new FakeLlm("Monza ha perso il 10,61% a novembre. Un capo a prezzo pieno si rende entro 30 giorni [policy-resi.md].");
        Answer a = assistant(new FakeLlm("{\"route\":\"BOTH\"}"), writer).ask("Quanto ha perso Monza e entro quanti giorni si rende un capo?");
        assertEquals(Route.BOTH, a.route());
        assertEquals(1 + 2 + 2 + 1, a.modelCalls());
        assertEquals(2, a.toolCalls());
        assertTrue(a.verified());
        assertEquals(List.of("policy-resi.md"), a.sources());
        String request = writer.lastUserMessage();
        assertTrue(request.contains("DATI:\nMonza ha perso il 10,61%."), request);
        assertTrue(request.contains("REGOLE AZIENDALI:\nUn capo a prezzo pieno"), request);
    }

    @Test
    void anInventedNumberIsSentBackOnceForCorrection() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 12,5% a novembre.");
        FakeLlm writer = new FakeLlm("Monza ha perso il 10,61% a novembre.");
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), writer).ask("Quanto ha perso Monza?");
        assertEquals(1, a.revisions());
        assertEquals("Monza ha perso il 10,61% a novembre.", a.text());
        assertTrue(a.verified());
        String request = writer.lastUserMessage();
        assertTrue(request.contains("12,5"), "il modello deve sapere quale numero è sospetto");
        assertTrue(request.contains("-10.61"), "e deve avere i risultati veri sotto gli occhi: " + request);
    }

    @Test
    void ifTheCorrectionStillInventsTheAnswerIsReturnedButMarkedAsNotVerified() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 12,5%.");
        FakeLlm writer = new FakeLlm("Monza ha perso il 13,7%.");
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), writer).ask("Quanto ha perso Monza?");
        assertEquals(1, a.revisions(), "una sola riscrittura: il ciclo non gira all'infinito");
        assertFalse(a.verified());
        assertEquals(List.of("13,7"), a.unsupportedNumbers());
        assertEquals(1, writer.calls());
    }

    @Test
    void ifTheWriterIsDownTheOriginalAnswerIsKeptAndStillMarked() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 12,5%.");
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), unreachableWriter()).ask("Quanto ha perso Monza?");
        assertEquals("Monza ha perso il 12,5%.", a.text());
        assertFalse(a.verified());
    }

    @Test
    void numbersWrittenInTheQuestionAreNotConsideredInvented() {
        dataLlm.text("Con uno sconto del 25% il prezzo scende di un quarto.");
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), unreachableWriter()).ask("Cosa succede con uno sconto del 25%?");
        assertTrue(a.verified(), a.unsupportedNumbers().toString());
    }

    @Test
    void anUnusableRouterAnswerSendsTheQuestionToBothSpecialists() {
        dataLlm.call("c1", "monthly_revenue", "{\"month\":\"2026-11\"}").text("Monza ha fatturato 78.659,12 euro.");
        policyLlm.text("Non trovo questa regola nei documenti aziendali.");
        FakeLlm writer = new FakeLlm("Monza ha fatturato 78.659,12 euro. Non trovo questa regola nei documenti aziendali.");
        Answer a = assistant(new FakeLlm("boh"), writer).ask("Quanto ha fatturato Monza?");
        assertEquals(Route.BOTH, a.route());
        assertTrue(a.routeFallback());
        assertEquals(2, dataLlm.calls());
        assertEquals(1, policyLlm.calls());
        assertTrue(a.verified());
    }

    @Test
    void ifTheWriterCannotComposeBothTextsAreReturnedAndTheAnswerIsIncomplete() {
        dataLlm.text("Monza ha fatturato 78.659,12 euro.");
        policyLlm.text("Non trovo questa regola nei documenti aziendali.");
        Answer a = assistant(new FakeLlm("{\"route\":\"BOTH\"}"), unreachableWriter()).ask("domanda");
        assertTrue(a.text().contains("Monza ha fatturato") && a.text().contains("Non trovo questa regola"));
        assertFalse(a.complete());
    }

    @Test
    void anAgentThatRunsOutOfTurnsMakesTheAnswerIncomplete() {
        for (int i = 0; i < 5; i++) {
            dataLlm.call("c" + i, "month_over_month", DATA_CALL);
        }
        Answer a = assistant(new FakeLlm("{\"route\":\"DATA\"}"), unreachableWriter()).ask("Quanto ha perso Monza?");
        assertFalse(a.complete());
    }

    @Test
    void theEvidenceOfOneQuestionDoesNotLeakIntoTheNext() {
        dataLlm.call("c1", "month_over_month", DATA_CALL).text("Monza ha perso il 10,61%.");
        dataLlm.text("Seregno cresce del 10,61%.");
        InsightAssistant assistant = assistant(new FakeLlm("{\"route\":\"DATA\"}", "{\"route\":\"DATA\"}"), unreachableWriter());
        assertTrue(assistant.ask("Quanto ha perso Monza?").verified());
        assertFalse(assistant.ask("E Seregno?").verified(), "senza nuova chiamata agli strumenti il numero non è più una prova");
    }
}
