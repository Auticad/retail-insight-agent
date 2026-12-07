package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.AgentResult;
import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.rag.DocSearchTool;
import io.github.auticad.retail.rag.EsRag;
import io.github.auticad.retail.rag.RagService;

import java.util.List;

/**
 * Esercizio 30.5: lo specialista come strumento. Invece di un router che decide PRIMA, un agente principale decide da solo se
 * chiamare lo specialista dei documenti. Modelli scritti a mano, ricerca vera: si vede che cosa succede e che cosa registra Evidence.
 */
public class Es30AgenteStrumento {

    public static void main(String[] args) throws Exception {
        RagService rag = EsRag.indice(0.2);
        Evidence evidenza = new Evidence();
        FakeToolLlm interno = new FakeToolLlm()
                .call("i1", "search_company_docs", "{\"query\":\"rendere un capo entro quanti giorni\"}")
                .text("I capi a prezzo pieno si rendono entro 30 giorni [policy-resi.md].");
        Agent specialista = new Agent(interno, evidenza.wrap(List.of(DocSearchTool.of(rag, 3))), "documenti", 4, null);

        FakeToolLlm principale = new FakeToolLlm()
                .call("p1", "ask_policy_agent", "{\"question\":\"Entro quanti giorni si può rendere un capo a prezzo pieno?\"}")
                .text("Un capo a prezzo pieno si rende entro 30 giorni [policy-resi.md].");
        Agent agentePrincipale = new Agent(principale,
                List.of(AgentAsTool.of("ask_policy_agent", "Specialista delle regole aziendali (resi, sconti, orari, procedure)", specialista)),
                "Rispondi usando gli specialisti.", 4, null);

        evidenza.addQuestion("Entro quanti giorni si può rendere un capo a prezzo pieno?");
        AgentResult r = agentePrincipale.run("Entro quanti giorni si può rendere un capo a prezzo pieno?");
        r.steps().forEach(System.out::println);
        System.out.println("RISPOSTA: " + r.answer());
        System.out.println("chiamate al modello principale: " + principale.calls() + ", al modello dello specialista: " + interno.calls());
        System.out.println("fonti registrate: " + evidenza.sources() + ", numeri ammessi: " + evidenza.numbers().stream().sorted().toList());
    }
}
