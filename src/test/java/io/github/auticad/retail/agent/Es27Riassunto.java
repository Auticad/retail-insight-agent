package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.FakeLlm;
import io.github.auticad.retail.ai.LlmException;

/**
 * Esercizi 27.3 e 27.4: la memoria con riassunto. FakeLlm fa da «modello che riassume»: così si vede QUANDO il programma
 * lo chiama, che cosa gli manda e che cosa succede se il servizio cade.
 */
public class Es27Riassunto {

    public static void main(String[] args) {
        System.out.println("=== Sei scambi, keepLast = 2");
        FakeLlm riassuntore = new FakeLlm("1. Monza ha fatturato 78.659,48 € a novembre (-10,56%). 2. Lissone 57.173,85 €.");
        SummaryMemory memoria = new SummaryMemory(riassuntore, 2);
        for (int i = 1; i <= 6; i++) {
            memoria.remember("Domanda " + i, "Risposta " + i);
            System.out.printf("dopo %d: messaggi in history=%d, riassunti=%d, chiamate al modello=%d%n",
                    i, memoria.history().size(), memoria.summaryCount(), riassuntore.calls());
        }
        memoria.history().forEach(m -> System.out.println("  " + m.role() + ": " + m.content().replace("\n", " ⏎ ")));
        System.out.println("--- ciò che il programma ha chiesto al modello:");
        System.out.println(riassuntore.requests.get(0).get(1).content());

        System.out.println("=== Il servizio cade durante la compressione");
        SummaryMemory fragile = new SummaryMemory(messaggi -> {
            throw new LlmException("servizio spento", 0, null);
        }, 1);
        fragile.remember("a", "b");
        fragile.remember("c", "d");
        try {
            fragile.remember("e", "f");
        } catch (LlmException e) {
            System.out.println("eccezione: " + e.getMessage());
        }
        System.out.println("messaggi dopo l'errore: " + fragile.history().size() + " (nessuno scambio è andato perso)");
    }
}
