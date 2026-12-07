package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.FakeLlm;

/**
 * Esercizio 27.4 (parte senza modello): la domanda «E Seregno?» non si capisce da sola. ChatSession la manda al modello
 * preceduta dagli scambi precedenti. Qui si vedono i messaggi che arrivano davvero alla terza chiamata.
 */
public class Es27Seguito {

    public static void main(String[] args) {
        FakeLlm modello = new FakeLlm(
                "{\"action\":\"monthly_revenue\",\"input\":{\"store_id\":\"S1\",\"month\":\"2026-11\"}}",
                "{\"action\":\"final\",\"answer\":\"Monza: 78.659,48 euro.\"}",
                "{\"action\":\"monthly_revenue\",\"input\":{\"store_id\":\"S4\",\"month\":\"2026-11\"}}",
                "{\"action\":\"final\",\"answer\":\"Seregno: 65.033,82 euro.\"}");
        ChatSession sessione = new ChatSession(
                new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 6, null), new TokenWindowMemory(500));
        System.out.println(sessione.ask("Quanto ha fatturato Monza a novembre?").answer());
        System.out.println(sessione.ask("E Seregno?").answer());

        System.out.println("--- messaggi inviati al modello alla terza chiamata (prima chiamata del secondo turno):");
        for (ChatMessage m : modello.requests.get(2)) {
            String testo = m.content().length() > 70 ? m.content().substring(0, 70) + "..." : m.content();
            System.out.println("  " + m.role() + ": " + testo);
        }
    }
}
