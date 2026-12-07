package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.FakeLlm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Esercizio 23.5: aggiungere uno strumento. Basta una descrizione, uno schema (qui senza parametri) e una funzione Java. */
public class Es23Today {

    public static void main(String[] args) {
        Tool oggi = Tool.of("today",
                "Restituisce la data di oggi nel formato AAAA-MM-GG. Usalo quando ti serve sapere che giorno è.",
                JsonSchema.object().build(),
                argomenti -> Map.of("oggi", Es.OGGI.toString()));

        List<Tool> strumenti = new ArrayList<>(Es.strumenti());
        strumenti.add(oggi);

        FakeLlm modello = new FakeLlm(
                "{\"action\":\"today\",\"input\":{}}",
                "{\"action\":\"final\",\"answer\":\"Oggi è il 2026-12-07.\"}");
        JsonActionAgent agente = new JsonActionAgent(modello, strumenti, Es.prompt(), 5, null);
        Es.stampa(agente.run("Che giorno è oggi?"));

        // lo strumento compare anche nelle istruzioni che il programma scrive per il modello
        System.out.println("NEL PROMPT: " + agente.systemPrompt().lines().filter(l -> l.startsWith("- today")).findFirst().orElse("(assente)"));
    }
}
