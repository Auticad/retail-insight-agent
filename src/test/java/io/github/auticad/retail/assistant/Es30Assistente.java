package io.github.auticad.retail.assistant;

import io.github.auticad.retail.agent.Agent;
import io.github.auticad.retail.agent.FakeRetailDataAccess;
import io.github.auticad.retail.agent.FakeToolLlm;
import io.github.auticad.retail.agent.RetailTools;
import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.rag.DocSearchTool;
import io.github.auticad.retail.rag.EsRag;
import io.github.auticad.retail.rag.RagService;

import java.util.List;

/**
 * Esercizio 30.2: l'assistente intero su una domanda che chiede dati E regole. I modelli sono scritti a mano, gli strumenti
 * e il ritrovamento sono veri: si vede la composizione e il controllo. Il secondo caso fa inventare un numero e una fonte al
 * compositore: il controllo li trova e chiede una sola riscrittura.
 */
public class Es30Assistente {

    public static void main(String[] args) throws Exception {
        RagService rag = EsRag.indice(0.2);
        for (String testoCompositore : List.of(
                "Monza ha fatturato 78.659,12 euro a novembre. I resi si accettano entro 30 giorni [policy-resi.md].",
                "Monza ha fatturato 91.000 euro a novembre. I resi si accettano entro 30 giorni [regole-segrete.md].")) {
            Evidence evidenza = new Evidence();
            var datiLlm = new FakeToolLlm().call("c1", "monthly_revenue", "{\"month\":\"2026-11\",\"store_id\":\"S1\"}")
                    .text("Monza ha fatturato 78.659,12 euro a novembre.");
            var docLlm = new FakeToolLlm().call("c1", "search_company_docs", "{\"query\":\"rendere un capo entro quanti giorni\"}")
                    .text("I resi si accettano entro 30 giorni [policy-resi.md].");
            var assistente = new InsightAssistant(new Router(new FakeLlm("{\"route\":\"BOTH\"}")),
                    new Agent(datiLlm, evidenza.wrap(new RetailTools(FakeRetailDataAccess.create()).all()), "dati", 4, null),
                    new Agent(docLlm, evidenza.wrap(List.of(DocSearchTool.of(rag, 3))), "documenti", 4, null),
                    new FakeLlm(testoCompositore, "Monza ha fatturato 78.659,12 euro a novembre. I resi si accettano entro 30 giorni [policy-resi.md]."),
                    evidenza);
            System.out.println("BOZZA DEL COMPOSITORE: " + testoCompositore);
            Answer a = assistente.ask("Quanto ha fatturato Monza a novembre e entro quanti giorni si rende un capo?");
            System.out.println("RISPOSTA: " + a.text());
            System.out.println("rotta " + a.route() + ", riscritture " + a.revisions() + ", fonti " + a.sources()
                    + ", citazioni sconosciute " + a.unknownCitations() + ", numeri non spiegati " + a.unsupportedNumbers()
                    + ", VERIFICATA " + a.verified() + "\n");
        }
    }
}
