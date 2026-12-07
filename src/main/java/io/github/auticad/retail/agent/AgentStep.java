package io.github.auticad.retail.agent;

/**
 * Un passo dell'agente, per la traccia: che cosa ha chiesto il modello, che cosa ha risposto lo strumento, che cosa è andato storto.
 *
 * @param number numero progressivo del giro (una chiamata al modello)
 * @param kind   "modello", "strumento", "risultato" o "errore"
 * @param name   nome dello strumento, se c'entra
 * @param detail argomenti, risultato (abbreviato) o messaggio d'errore
 */
public record AgentStep(int number, String kind, String name, String detail) {

    @Override
    public String toString() {
        return number + " " + kind + (name.isEmpty() ? "" : " " + name) + ": " + detail;
    }
}
