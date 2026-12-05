package io.github.auticad.retail.ai;

import java.util.List;

/**
 * Astrazione del modello linguistico: il resto dell'applicazione dipende solo da questa interfaccia.
 * Nei test la implementa un oggetto finto, così tutta la logica si prova senza rete e senza modello.
 */
public interface LlmClient {

    /** Risposta del modello con i dati che servono a controllarla (finishReason) e a misurarla (token, tempo). */
    record Reply(String text, String finishReason, int inputTokens, int outputTokens, long millis) {

        /** Vero se la risposta è stata tagliata dal limite di token: il testo, e il JSON, sono incompleti. */
        public boolean truncated() {
            return "length".equals(finishReason);
        }
    }

    Reply chat(List<ChatMessage> messages);

    default String ask(String system, String user) {
        return chat(List.of(ChatMessage.system(system), ChatMessage.user(user))).text();
    }

    /** Nome del modello e indirizzo, da mostrare all'utente; non contiene mai la chiave API. */
    default String describe() {
        return "modello non specificato";
    }

    /** Falso se i testi inviati escono dal computer. */
    default boolean isLocal() {
        return true;
    }
}
