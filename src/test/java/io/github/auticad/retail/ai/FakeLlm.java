package io.github.auticad.retail.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** LlmClient programmabile: restituisce le risposte in coda e registra ciò che gli viene chiesto. */
public class FakeLlm implements LlmClient {

    private final Deque<Reply> answers = new ArrayDeque<>();
    public final List<List<ChatMessage>> requests = new ArrayList<>();

    public FakeLlm(String... texts) {
        for (String t : texts) {
            answers.add(reply(t, "stop"));
        }
    }

    public FakeLlm then(String text, String finishReason) {
        answers.add(reply(text, finishReason));
        return this;
    }

    private static Reply reply(String text, String finishReason) {
        return new Reply(text, finishReason, 100, 20, 50);
    }

    public int calls() {
        return requests.size();
    }

    /** L'ultimo messaggio dell'ultima richiesta ricevuta. */
    public String lastUserMessage() {
        List<ChatMessage> last = requests.get(requests.size() - 1);
        return last.get(last.size() - 1).content();
    }

    @Override
    public Reply chat(List<ChatMessage> messages) {
        requests.add(List.copyOf(messages));
        if (answers.isEmpty()) {
            throw new AssertionError("chiamata non prevista al modello");
        }
        return answers.removeFirst();
    }

    @Override
    public String describe() {
        return "modello finto";
    }
}
