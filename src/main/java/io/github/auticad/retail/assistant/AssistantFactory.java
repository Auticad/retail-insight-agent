package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.AgentRunner;
import io.github.auticad.retail.agent.AgentStep;
import io.github.auticad.retail.agent.Prompts;
import io.github.auticad.retail.agent.RetailData;
import io.github.auticad.retail.agent.RetailTools;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.PromptTemplate;
import io.github.auticad.retail.rag.DocSearchTool;
import io.github.auticad.retail.rag.RagService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Mette insieme le parti: gli strumenti sui dati, quello sui documenti, i due agenti, il router e il controllo.
 *
 * Servono due client dello stesso modello: {@code jsonLlm} (formato JSON forzato) per il router e per la modalità json,
 * {@code textLlm} (testo libero) per comporre e riscrivere le risposte: il formato JSON forzato romperebbe un testo in prosa.
 */
public final class AssistantFactory {

    private AssistantFactory() {
    }

    public static InsightAssistant create(String mode, ToolLlm toolLlm, LlmClient jsonLlm, LlmClient textLlm, RetailData data, RagService rag,
                                          LocalDate today, LocalDate dataFrom, LocalDate dataTo, int maxSteps,
                                          Consumer<AgentStep> observer) {
        Evidence evidence = new Evidence();
        List<Tool> dataTools = evidence.wrap(new RetailTools(data).all());
        List<Tool> docTools = evidence.wrap(List.of(DocSearchTool.of(rag, 3)));
        AgentRunner dataAgent = AgentModes.create(mode, toolLlm, jsonLlm, dataTools,
                Prompts.dataAnalyst(today, dataFrom, dataTo), maxSteps, observer);
        AgentRunner policyAgent = AgentModes.create(mode, toolLlm, jsonLlm, docTools,
                PromptTemplate.load("policy-assistant").render(Map.of()), maxSteps, observer);
        return new InsightAssistant(new Router(jsonLlm), dataAgent, policyAgent, textLlm, evidence);
    }
}
