package io.github.auticad.retail.agent;

/**
 * Esercizio 25.2: lo schema JSON che il modello legge. Stampa lo schema di top_products_by_margin, generato da JsonSchema:
 * confrontalo con quello che hai scritto a mano.
 */
public class Es25Schema {

    public static void main(String[] args) {
        Tool strumento = Es.strumento("top_products_by_margin");
        System.out.println(strumento.name() + ": " + strumento.description());
        System.out.println(strumento.parameters().toPrettyString());
    }
}
