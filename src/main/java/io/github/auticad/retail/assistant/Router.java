package io.github.auticad.retail.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.auticad.retail.ai.ChatMessage;
import io.github.auticad.retail.ai.LlmClient;
import io.github.auticad.retail.ai.ModelJson;
import io.github.auticad.retail.ai.PromptTemplate;

import java.util.List;
import java.util.Map;

/**
 * Decide a quale specialista va una domanda. È una sola chiamata al modello con una risposta di una parola (in JSON):
 * il compito più semplice che si può dare a un modello, e per questo il primo da misurare.
 *
 * Se la risposta non è utilizzabile (JSON non valido, rotta sconosciuta, modello non raggiungibile) il ripiego è
 * {@link Route#BOTH}: costa una chiamata in più ma non nega mai una risposta a chi aveva diritto di riceverla.
 */
public final class Router {

    /** @param fallback vero se la rotta è il ripiego e non la scelta del modello */
    public record Decision(Route route, boolean fallback, int inputTokens, int outputTokens, String detail) {
    }

    private final LlmClient llm;
    private final String system;

    public Router(LlmClient llm) {
        this.llm = llm;
        this.system = PromptTemplate.load("router").render(Map.of());
    }

    public Decision classify(String question) {
        LlmClient.Reply reply;
        try {
            reply = llm.chat(List.of(ChatMessage.system(system), ChatMessage.user(question)));
        } catch (RuntimeException e) {
            return new Decision(Route.BOTH, true, 0, 0, "modello non raggiungibile: " + e.getMessage());
        }
        try {
            JsonNode json = ModelJson.object(reply.text());
            String value = ModelJson.text(json, "route").toUpperCase(java.util.Locale.ROOT);
            return new Decision(Route.valueOf(value), false, reply.inputTokens(), reply.outputTokens(), reply.text());
        } catch (IllegalArgumentException e) {
            return new Decision(Route.BOTH, true, reply.inputTokens(), reply.outputTokens(),
                    "risposta non utilizzabile: " + reply.text().strip());
        }
    }
}
