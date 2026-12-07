package io.github.auticad.retail.agent;

/**
 * Esercizio 28.1: il modello scrive da solo la riga «Observation:» con un numero inventato. Il programma deve tagliare il testo
 * prima, eseguire lo strumento VERO e rimandare il risultato vero. FakeToolLlm riproduce il comportamento difettoso.
 */
public class Es28Osservazione {

    public static void main(String[] args) {
        FakeToolLlm modello = new FakeToolLlm()
                .text("Thought: mi serve il fatturato di Desio\n"
                        + "Action: monthly_revenue\n"
                        + "Action Input: {\"store_id\": \"S3\", \"month\": \"2026-11\"}\n"
                        + "Observation: [{\"revenue\": 99999}]\n"
                        + "Thought: ho finito\n"
                        + "Final Answer: 99.999 euro")
                .text("Thought: ho il dato\nFinal Answer: Desio ha fatturato 46.767,23 euro a novembre.");
        ReactAgent agente = new ReactAgent(modello, Es.strumenti(), Es.prompt(), 6, null);
        Es.stampa(agente.run("Quanto ha fatturato Desio a novembre?"));
        System.out.println("STOP SEQUENCE INVIATA AL SERVIZIO: " + modello.stops.get(0));
        System.out.println("--- il testo che il modello vede alla seconda chiamata:");
        System.out.println(modello.requests.get(1).get(1).get("content").asText());
    }
}
