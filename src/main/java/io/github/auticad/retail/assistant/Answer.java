package io.github.auticad.retail.assistant;

import java.util.List;

/**
 * La risposta dell'assistente con tutto ciò che serve per fidarsene o no.
 *
 * @param text              il testo per l'utente
 * @param route             lo specialista scelto dal router
 * @param routeFallback     vero se la rotta è il ripiego perché il router non ha dato una risposta valida
 * @param sources           i documenti citati nel testo che gli strumenti hanno davvero recuperato
 * @param unknownCitations  documenti citati nel testo ma mai recuperati: la fonte è inventata
 * @param unsupportedNumbers numeri del testo che non risultano né dagli strumenti né dalla domanda; vuota = verificata
 * @param revisions         quante volte il testo è stato riscritto dopo il controllo
 * @param modelCalls        chiamate al modello in tutto (router, agenti, composizione, revisione)
 * @param toolCalls         chiamate agli strumenti
 * @param complete          falso se un agente si è fermato per il limite di giri o per una risposta inutilizzabile
 */
public record Answer(String text, Route route, boolean routeFallback, List<String> sources, List<String> unknownCitations,
                     List<String> unsupportedNumbers, int revisions, int modelCalls, long toolCalls,
                     int inputTokens, int outputTokens, boolean complete) {

    public Answer {
        sources = List.copyOf(sources);
        unknownCitations = List.copyOf(unknownCitations);
        unsupportedNumbers = List.copyOf(unsupportedNumbers);
    }

    /**
     * Ogni numero del testo è spiegato dalle prove e ogni documento citato è stato davvero letto.
     * Non vuol dire che il testo sia giusto: vuol dire che non inventa cifre né fonti.
     */
    public boolean verified() {
        return unsupportedNumbers.isEmpty() && unknownCitations.isEmpty();
    }
}
