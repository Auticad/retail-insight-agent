package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;

import java.util.List;

/**
 * Esercizio 23.4: lo stesso ciclo, con un modello vero. Servono Ollama acceso e LLM_MODEL=gemma3:1b (variabile d'ambiente).
 * Il modello è piccolo e le risposte possono essere sbagliate: qui interessa se il FORMATO regge, non se la risposta è bella.
 */
public class Es23Modello {

    public static void main(String[] args) {
        LlmClient modello = OpenAiCompatibleClient.fromEnv(0.1, true);       // true = formato JSON obbligatorio
        System.out.println("Modello: " + modello.describe());
        JsonActionAgent agente = new JsonActionAgent(modello, Es.strumenti(), Es.prompt(), 8, passo -> System.out.println("  · " + passo));
        for (String domanda : List.of(
                "Quali sono i negozi della catena?",
                "Quanto ha fatturato Desio a novembre?",
                "Quanto ha perso Monza a novembre rispetto a ottobre?")) {
            System.out.println();
            System.out.println("DOMANDA: " + domanda);
            long inizio = System.nanoTime();
            AgentResult esito = agente.run(domanda);
            System.out.printf("RISPOSTA: %s%n(chiamate al modello: %d, strumenti: %d, completo: %s, %.1f s)%n",
                    esito.answer(), esito.modelCalls(), esito.toolCalls(), esito.complete(), (System.nanoTime() - inizio) / 1e9);
        }
    }
}
