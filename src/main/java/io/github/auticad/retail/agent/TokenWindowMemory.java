package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Conserva gli scambi più recenti entro un budget di token <em>stimato</em> (circa 4 caratteri per token).
 *
 * Il vincolo è il budget e non il numero di messaggi: dieci messaggi possono pesare 200 token o 20.000.
 * Si scartano sempre scambi interi (domanda + risposta), mai metà: una risposta senza la sua domanda confonde il modello.
 * L'ultimo scambio resta comunque: senza di lui la memoria non servirebbe a niente, anche se da solo supera il budget.
 */
public final class TokenWindowMemory implements ConversationMemory {

    private record Exchange(ChatMessage question, ChatMessage answer) {
        int tokens() {
            return estimateTokens(question) + estimateTokens(answer);
        }
    }

    private final Deque<Exchange> exchanges = new ArrayDeque<>();
    private final int maxTokens;

    public TokenWindowMemory(int maxTokens) {
        if (maxTokens < 1) {
            throw new IllegalArgumentException("il budget deve essere almeno 1 token: " + maxTokens);
        }
        this.maxTokens = maxTokens;
    }

    /** Stima grossolana ma stabile: serve a confrontare e a limitare, non a fatturare. */
    static int estimateTokens(ChatMessage message) {
        return message.content().length() / 4 + 4;
    }

    @Override
    public void remember(String question, String answer) {
        exchanges.addLast(new Exchange(ChatMessage.user(question), ChatMessage.assistant(answer)));
        while (exchanges.size() > 1 && tokens() > maxTokens) {
            exchanges.removeFirst();
        }
    }

    @Override
    public List<ChatMessage> history() {
        List<ChatMessage> out = new ArrayList<>();
        for (Exchange e : exchanges) {
            out.add(e.question());
            out.add(e.answer());
        }
        return List.copyOf(out);
    }

    public int tokens() {
        return exchanges.stream().mapToInt(Exchange::tokens).sum();
    }

    /** Numero di messaggi conservati (due per scambio). */
    public int size() {
        return exchanges.size() * 2;
    }
}
