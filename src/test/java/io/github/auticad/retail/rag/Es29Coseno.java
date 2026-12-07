package io.github.auticad.retail.rag;

import java.util.List;

/**
 * Esercizio 29.1: la somiglianza tra testi è un numero. Si calcola il coseno tra coppie di frasi, con i prefissi che il modello
 * nomic-embed-text richiede (search_document / search_query), e si controlla che sui vettori normalizzati coseno e prodotto scalare coincidano.
 */
public class Es29Coseno {

    public static void main(String[] args) {
        EmbeddingClient e = EsRag.embedding();
        String domanda = "Entro quanti giorni posso rendere un capo?";
        List<String> frasi = List.of(
                "Il cliente può rendere il capo entro 30 giorni con lo scontrino.",
                "Il cambio merce è ammesso solo con il cartellino originale.",
                "Il negozio di Monza è aperto dalle 10 alle 20.",
                "La procedura di inventario si svolge a fine mese.");
        float[] q = e.embedQuery(domanda);
        System.out.println("dimensioni: " + q.length + ", lunghezza del vettore: " + EsRag.punti(Math.sqrt(Vectors.dot(q, q))));
        System.out.println("DOMANDA: " + domanda);
        for (String f : frasi) {
            float[] d = e.embedDocument(f);
            System.out.println(EsRag.punti(Vectors.cosine(q, d)) + "  coseno   " + EsRag.punti(Vectors.dot(q, d)) + "  prodotto   " + f);
        }
    }
}
