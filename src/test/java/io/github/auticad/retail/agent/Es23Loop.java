package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.FakeLlm;

/**
 * Esercizio 23.3: il ciclo agentico senza un modello vero. FakeLlm restituisce risposte scritte da te, il resto è codice vero:
 * gli strumenti leggono il database. Serve a vedere COSA fa il programma a ogni passo, indipendentemente da quanto è bravo il modello.
 */
public class Es23Loop {

    public static void main(String[] args) {
        System.out.println("=== Scenario 1: tutto va bene");
        FakeLlm modello = new FakeLlm(
                "{\"action\":\"list_stores\",\"input\":{}}",
                "{\"action\":\"monthly_revenue\",\"input\":{\"store_id\":\"S3\",\"month\":\"2026-11\"}}",
                "{\"action\":\"final\",\"answer\":\"Desio ha fatturato 46.767,23 euro a novembre.\"}");
        Es.stampa(new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 6, null).run("Quanto ha fatturato Desio a novembre?"));

        System.out.println();
        System.out.println("=== Scenario 2: il modello sbaglia formato, poi sbaglia il codice del negozio, poi corregge");
        modello = new FakeLlm(
                "Certo! Ecco il fatturato di Desio.",
                "{\"action\":\"monthly_revenue\",\"input\":{\"store_id\":\"S9\"}}",
                "{\"action\":\"monthly_revenue\",\"input\":{\"store_id\":\"S3\",\"month\":\"2026-11\"}}",
                "{\"action\":\"final\",\"answer\":\"46.767,23 euro\"}");
        Es.stampa(new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 6, null).run("Quanto ha fatturato Desio a novembre?"));
        // il messaggio che il programma ha rimandato al modello dopo il primo errore
        System.out.println("MESSAGGIO DOPO IL PRIMO ERRORE: " + modello.requests.get(1).get(modello.requests.get(1).size() - 1).content());
    }
}
