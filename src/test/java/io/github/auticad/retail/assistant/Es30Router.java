package io.github.auticad.retail.assistant;

import io.github.auticad.retail.ai.FakeLlm;

import java.util.List;

/**
 * Esercizio 30.1: il router. Il modello risponde con una rotta in JSON; se la risposta non è utilizzabile si ripiega su BOTH
 * (costa di più ma non perde la domanda). Qui il modello è scritto a mano per mostrare i quattro casi.
 */
public class Es30Router {

    public static void main(String[] args) {
        List<String> risposte = List.of("{\"route\":\"DATA\"}", "{\"route\":\"POLICY\"}", "{\"route\":\"BOTH\"}",
                "{\"route\":\"OUT_OF_SCOPE\"}", "forse DATA?", "{\"route\":\"MAGAZZINO\"}");
        for (String r : risposte) {
            Router.Decision d = new Router(new FakeLlm(r)).classify("domanda di prova");
            System.out.printf("modello: %-28s -> rotta %-12s ripiego: %s%n", r, d.route(), d.fallback());
        }
    }
}
