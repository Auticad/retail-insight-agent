package io.github.auticad.retail.rag;

import java.util.List;

/** Esercizio 29.3: si indicizza la cartella dei documenti e si legge il resoconto. Poi si cerca con tre domande. */
public class Es29Indice {

    public static void main(String[] args) throws Exception {
        RagService rag = new RagService(EsRag.embedding(), new InMemoryVectorStore(), new Chunker(), 0.2);
        RagService.IndexReport r = rag.indexDirectory(EsRag.DOCUMENTI);
        System.out.println(r.documents() + " documenti, " + r.chunks() + " frammenti, in quarantena: " + r.quarantined().size());
        for (String domanda : List.of("Entro quanti giorni posso rendere un capo?", "Chi autorizza uno sconto oltre il 20%?",
                "A che ora apre il negozio di Monza?")) {
            System.out.println("\n" + domanda);
            EsRag.stampa(rag.search(domanda, 3));
        }
    }
}
