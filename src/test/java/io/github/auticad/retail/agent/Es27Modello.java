package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;

/**
 * Esercizio 27.4 (parte con il modello vero): stessa conversazione di Es27Seguito, ma con gemma3:1b (LLM_MODEL).
 * Interessa una cosa sola: alla seconda domanda il modello usa il codice S4 e il mese 2026-11 senza che glieli ridica l'utente?
 */
public class Es27Modello {

    public static void main(String[] args) {
        LlmClient modello = OpenAiCompatibleClient.fromEnv(0.1, true);
        System.out.println("Modello: " + modello.describe());
        JsonActionAgent agente = new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 8, passo -> System.out.println("  · " + passo));
        ChatSession sessione = new ChatSession(agente, new TokenWindowMemory(1_000));
        for (String domanda : new String[]{"Quanto ha fatturato Monza a novembre?", "E Seregno?"}) {
            System.out.println();
            System.out.println("DOMANDA: " + domanda);
            AgentResult esito = sessione.ask(domanda);
            System.out.println("RISPOSTA: " + esito.answer() + "  (completo: " + esito.complete() + ")");
        }
    }
}
