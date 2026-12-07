package io.github.auticad.retail.agent;

/**
 * Esercizio 28.2: che cosa fa il parser ReAct con sei testi. Prima di lanciare, scrivi su carta l'esito che prevedi per ognuno
 * (azione eseguita? risposta finale? niente?), poi confronta.
 */
public class Es28Parser {

    public static void main(String[] args) {
        String[] testi = {
                "Thought: mi serve la lista\nAction: list_stores\nAction Input: {}",
                "Final Answer: 42",
                "Final Answer: 42\nAction: list_stores",
                "Action: list_stores\nFinal Answer: 42",
                "Ciao a tutti",
                "Thought: serve Desio\nAction: monthly_revenue\nAction Input: {'store_id': 'S3'}",
        };
        for (String testo : testi) {
            System.out.println(testo.replace("\n", " ⏎ "));
            System.out.println("    => " + ReactAgent.parse(testo));
        }
    }
}
