package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.LlmException;

/** Esercizio 26.5: un modello (finto) che chiama sempre lo stesso strumento. Il budget lo ferma prima del limite di giri. */
public class Es26Budget {

    public static void main(String[] args) {
        FakeToolLlm modello = new FakeToolLlm()
                .call("c1", "list_stores", "{}").call("c2", "list_stores", "{}")
                .call("c3", "list_stores", "{}").call("c4", "list_stores", "{}")
                .text("fine");
        BudgetedLlm conBudget = new BudgetedLlm(modello, 250);
        Agent agente = new Agent(conBudget, Es.strumenti(), Es.prompt(), 8, passo -> System.out.println("  · " + passo));
        try {
            agente.run("Quanti negozi ci sono?");
        } catch (LlmException e) {
            System.out.println("INTERROTTO: " + e.getMessage());
        }
        System.out.println("chiamate al modello eseguite: " + modello.calls());
    }
}
