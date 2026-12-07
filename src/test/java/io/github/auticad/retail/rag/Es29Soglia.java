package io.github.auticad.retail.rag;

import java.util.List;

/**
 * Esercizio 29.4: la ricerca restituisce SEMPRE i k più vicini, anche quando nessun documento c'entra. Si confrontano i punteggi
 * di domande che i documenti coprono e di domande che non coprono, per scegliere una soglia con dei numeri e non a occhio.
 * Con l'embedding finto i numeri sono molto più bassi di quelli di un modello vero: la soglia si calibra sul PC, con Ollama.
 */
public class Es29Soglia {

    public static void main(String[] args) throws Exception {
        RagService rag = EsRag.indice(0.0);
        List<String> coperte = List.of("Entro quanti giorni posso rendere un capo?", "Chi autorizza uno sconto oltre il 20%?",
                "Come si registra un trasferimento di merce tra negozi?", "Quando chiude la cassa il sabato?");
        List<String> fuori = List.of("Qual è la capitale della Mongolia?", "Come si cucina il risotto?", "Chi ha vinto il campionato di calcio?");
        System.out.println("DOMANDE COPERTE: miglior punteggio");
        coperte.forEach(d -> stampaMigliore(rag, d));
        System.out.println("DOMANDE FUORI TEMA: miglior punteggio");
        fuori.forEach(d -> stampaMigliore(rag, d));
        System.out.println("soglia attuale del programma: " + RagService.DEFAULT_MIN_SCORE);
    }

    private static void stampaMigliore(RagService rag, String domanda) {
        try {
            List<ScoredChunk> r = rag.searchAll(domanda, 1);
            System.out.println("  " + EsRag.punti(r.get(0).score()) + "  " + domanda + "  ->  " + r.get(0).chunk().source());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
