package io.github.auticad.retail.assistant;

/** Dove va una domanda: ai dati di vendita, ai documenti aziendali, a entrambi, oppure da nessuna parte. */
public enum Route {
    /** Servono cifre sulle vendite: fatturato, margini, classifiche, confronti. */
    DATA,
    /** Serve una regola o una procedura scritta nei documenti. */
    POLICY,
    /** Servono sia le cifre sia la regola. */
    BOTH,
    /** Non riguarda né i dati né i documenti: l'assistente non risponde. */
    OUT_OF_SCOPE
}
