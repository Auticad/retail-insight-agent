package io.github.auticad.retail.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Conversazione con memoria a finestra. L'API non ricorda nulla: la memoria è la cronologia
 * che questo oggetto rimanda a ogni chiamata. Conserva sempre il messaggio system e gli ultimi scambi.
 */
public class Conversation {

    private final LlmClient llm;
    private final ChatMessage system;
    private final List<ChatMessage> history = new ArrayList<>();
    private final int maxExchanges;

    /** @param maxExchanges quante coppie domanda-risposta precedenti accompagnano la nuova domanda */
    public Conversation(LlmClient llm, String systemPrompt, int maxExchanges) {
        if (maxExchanges < 0) {
            throw new IllegalArgumentException("numero di scambi negativo: " + maxExchanges);
        }
        this.llm = Objects.requireNonNull(llm);
        this.system = ChatMessage.system(systemPrompt);
        this.maxExchanges = maxExchanges;
    }

    /** Invia un messaggio. Se la chiamata fallisce la cronologia resta com'era. */
    public String send(String userText) {
        ChatMessage question = ChatMessage.user(userText);
        List<ChatMessage> request = new ArrayList<>();
        request.add(system);
        request.addAll(history);
        request.add(question);
        String answer = llm.chat(request).text();
        history.add(question);
        history.add(ChatMessage.assistant(answer));
        // si scarta a coppie, così la cronologia non inizia mai con una risposta senza la sua domanda
        while (history.size() > 2 * maxExchanges) {
            history.subList(0, 2).clear();
        }
        return answer;
    }

    public void reset() {
        history.clear();
    }

    /** Messaggi in memoria, escluso quello di sistema. */
    public int size() {
        return history.size();
    }
}
