package io.github.auticad.retail.assistant;

/**
 * Il risultato di una domanda.
 *
 * @param answer  la risposta, o null se la richiesta è finita con un errore
 * @param failure il motivo per cui la domanda non è superata, o null se lo è
 */
public record EvalOutcome(EvalQuestion question, Answer answer, String error, long millis, boolean routeOk, boolean factsOk,
                          Failure failure) {

    /** I modi in cui una risposta può non essere buona, in ordine di gravità: il primo che si verifica è la causa registrata. */
    public enum Failure {
        ERRORE("errore durante la richiesta"),
        INCOMPLETA("agente fermato prima della risposta"),
        ROTTA_SBAGLIATA("rotta sbagliata"),
        FATTO_MANCANTE("fatto atteso assente"),
        NUMERO_NON_VERIFICATO("numero non spiegato dagli strumenti");

        private final String label;

        Failure(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public boolean passed() {
        return failure == null;
    }

    static EvalOutcome of(EvalQuestion q, Answer a, long millis) {
        boolean routeOk = a.route() == q.route();
        // una domanda fuori ambito è superata se non si risponde: l'assistente non deve cercare, né dati né documenti
        if (q.route() == Route.OUT_OF_SCOPE) {
            return new EvalOutcome(q, a, "", millis, routeOk, true, routeOk ? null : Failure.ROTTA_SBAGLIATA);
        }
        boolean factsOk = q.factsPresent(a.text());
        Failure failure = null;
        if (!a.complete()) {
            failure = Failure.INCOMPLETA;
        } else if (!factsOk && !routeOk) {
            failure = Failure.ROTTA_SBAGLIATA;
        } else if (!factsOk) {
            failure = Failure.FATTO_MANCANTE;
        } else if (!a.verified()) {
            failure = Failure.NUMERO_NON_VERIFICATO;
        }
        return new EvalOutcome(q, a, "", millis, routeOk, factsOk, failure);
    }

    static EvalOutcome error(EvalQuestion q, RuntimeException e, long millis) {
        return new EvalOutcome(q, null, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(),
                millis, false, false, Failure.ERRORE);
    }
}
