package io.github.auticad.retail.agent;

/**
 * Esercizio 26.1: i messaggi che il programma manda al modello nella SECONDA chiamata, dopo aver eseguito lo strumento.
 * È la cronologia completa: ricostruirla a mano è il modo migliore per capire il protocollo.
 */
public class Es26Giro {

    public static void main(String[] args) {
        FakeToolLlm modello = new FakeToolLlm()
                .call("c1", "month_over_month", "{\"month\":\"2026-11\",\"store_id\":\"S1\"}")
                .text("Monza a novembre ha fatturato 78.659,48 euro, in calo del 10,56% rispetto a ottobre.");
        Agent agente = new Agent(modello, Es.strumenti(), Es.prompt(), 8, null);
        AgentResult esito = agente.run("Quanto ha perso Monza a novembre rispetto a ottobre?");
        Es.stampa(esito);
        System.out.println();
        System.out.println("=== messaggi della seconda chiamata (il prompt di sistema è abbreviato)");
        modello.requests.get(1).forEach(m -> {
            if (m.path("role").asText().equals("system")) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) m).put("content", "(prompt di sistema...)");
            }
        });
        System.out.println(modello.requests.get(1).toPrettyString());
    }
}
