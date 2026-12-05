package io.github.auticad.retail.ai;

/**
 * Il modello non ha risposto come previsto.
 * Unchecked, come WeatherException: il menu la intercetta in un punto solo.
 */
public class LlmException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** La rete non ha portato a una risposta HTTP (servizio spento, porta sbagliata): può valere la pena riprovare. */
    public static final int NETWORK = -1;

    /** Errore che ripetere non risolve (tempo scaduto, interruzione, risposta incomprensibile). */
    public static final int NOT_RETRYABLE = -2;

    private final int status;

    public LlmException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int status() {
        return status;
    }

    /** 429 (troppe richieste), 5xx e rete caduta sono temporanei: ha senso riprovare. */
    public boolean retryable() {
        return status == 429 || status >= 500 || status == NETWORK;
    }
}
