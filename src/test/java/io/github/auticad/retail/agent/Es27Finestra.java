package io.github.auticad.retail.agent;

/**
 * Esercizio 27.1: la finestra a token. Otto scambi, budget di 120 token (stima: 4 caratteri = 1 token, più 4 per messaggio).
 * Guarda quando gli scambi più vecchi vengono scartati e perché il numero di messaggi non cresce in modo regolare.
 */
public class Es27Finestra {

    public static void main(String[] args) {
        TokenWindowMemory memoria = new TokenWindowMemory(120);
        String[] domande = {"Quanto ha fatturato Monza a novembre?", "E Lissone?", "E Desio?", "E Seregno?",
                "E Arcore?", "Qual è il migliore?", "E il peggiore?", "Riassumi in una frase"};
        for (int i = 0; i < domande.length; i++) {
            String risposta = "Risposta " + (i + 1) + ": " + "x".repeat(i % 3 == 0 ? 60 : 30);
            memoria.remember(domande[i], risposta);
            System.out.printf("dopo lo scambio %d: scambi in memoria=%d, messaggi=%d, token stimati=%d%n",
                    i + 1, memoria.history().size() / 2, memoria.history().size(), memoria.tokens());
        }
        System.out.println("il più vecchio rimasto è: " + memoria.history().get(0).content());

        // caso limite: uno scambio da solo più grande del budget
        TokenWindowMemory stretta = new TokenWindowMemory(10);
        stretta.remember("domanda lunga ".repeat(20), "risposta lunga ".repeat(20));
        System.out.println("budget 10, ma lo scambio pesa " + stretta.tokens() + " token: scambi in memoria=" + stretta.history().size() / 2);
    }
}
