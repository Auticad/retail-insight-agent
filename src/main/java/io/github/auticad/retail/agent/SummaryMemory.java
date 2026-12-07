package io.github.auticad.retail.agent;

import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.LlmClient;

import java.util.ArrayList;
import java.util.List;

/**
 * Conserva integri gli ultimi {@code keepLast} scambi e comprime i più vecchi in un riassunto scritto dal modello.
 *
 * Costa una chiamata in più al modello e ha un rischio: ciò che il riassunto omette è perso. Per questo il prompt chiede
 * di conservare numeri, nomi e decisioni, e il riassunto precedente rientra nel successivo (si comprime anche il riassunto).
 * Se il modello non è raggiungibile, la compressione fallisce senza perdere nulla: gli scambi restano dove sono.
 */
public final class SummaryMemory implements ConversationMemory {

    private record Exchange(String question, String answer) {
    }

    private final LlmClient llm;
    private final int keepLast;
    private final List<Exchange> recent = new ArrayList<>();
    private String summary = "";
    private int summaries;

    public SummaryMemory(LlmClient llm, int keepLast) {
        if (keepLast < 1) {
            throw new IllegalArgumentException("keepLast deve essere almeno 1: " + keepLast);
        }
        this.llm = llm;
        this.keepLast = keepLast;
    }

    @Override
    public void remember(String question, String answer) {
        recent.add(new Exchange(question, answer));
        if (recent.size() > keepLast * 2) {
            compress();
        }
    }

    private void compress() {
        List<Exchange> old = recent.subList(0, recent.size() - keepLast);
        StringBuilder text = new StringBuilder("Riassunto precedente: ")
                .append(summary.isBlank() ? "(nessuno)" : summary).append("\n\nScambi da riassumere:\n");
        for (Exchange e : old) {
            text.append("Utente: ").append(e.question()).append("\nAssistente: ").append(e.answer()).append('\n');
        }
        String result = llm.ask("""
                Riassumi la conversazione in massimo 5 punti, conservando numeri, nomi di negozi e prodotti,
                decisioni prese e domande ancora aperte. Niente commenti.""", text.toString()).strip();
        // solo dopo la risposta del modello si tolgono gli scambi: se ask() lancia un'eccezione non si perde niente
        summary = result;
        summaries++;
        old.clear();
    }

    @Override
    public List<ChatMessage> history() {
        List<ChatMessage> out = new ArrayList<>();
        if (!summary.isBlank()) {
            out.add(ChatMessage.system("Riassunto della conversazione precedente:\n" + summary));
        }
        for (Exchange e : recent) {
            out.add(ChatMessage.user(e.question()));
            out.add(ChatMessage.assistant(e.answer()));
        }
        return List.copyOf(out);
    }

    public String summary() {
        return summary;
    }

    /** Quante volte è stata fatta la compressione (ognuna costa una chiamata al modello). */
    public int summaryCount() {
        return summaries;
    }
}
