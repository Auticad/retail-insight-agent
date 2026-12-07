package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.FakeLlm;

/** Esercizio 23.6: che cosa succede se il modello non si ferma mai. Il limite di passi è il guardrail più semplice. */
public class Es23Limit {

    public static void main(String[] args) {
        String ripete = "{\"action\":\"list_stores\",\"input\":{}}";
        FakeLlm modello = new FakeLlm(ripete, ripete, ripete);
        Es.stampa(new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 2, null).run("Quanti negozi ci sono?"));
    }
}
