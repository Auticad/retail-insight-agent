package io.github.auticad.retail.tools;

import io.github.auticad.retail.agent.JsonSchema;
import io.github.auticad.retail.agent.Tool;
import io.github.auticad.retail.agent.ToolChatClient;
import io.github.auticad.retail.agent.ToolLlm;
import io.github.auticad.retail.agent.ToolsNotSupportedException;
import io.github.auticad.retail.agent.Turn;
import io.github.auticad.retail.ai.LlmException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Tappa 25: dice, per ogni modello indicato, se supporta il tool calling nativo. Manda una domanda che richiede uno strumento
 * finto ({@code current_time}) e guarda che cosa risponde il servizio.
 *
 * Uso: {@code mvn -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.ToolSupportCheck" "-Dexec.args=gemma3:1b llama3.2:latest"}
 * Indirizzo e chiave arrivano da LLM_BASE_URL e LLM_API_KEY. Non serve il database.
 */
public final class ToolSupportCheck {

    private ToolSupportCheck() {
    }

    public static void main(String[] args) {
        List<String> models = args.length > 0 ? List.of(args)
                : List.of(System.getenv("LLM_MODEL") == null ? "llama3.1:8b" : System.getenv("LLM_MODEL"));
        for (String model : models) {
            ToolChatClient client = ToolChatClient.fromEnv(key -> key.equals("LLM_MODEL") ? model : System.getenv(key), 0.0);
            System.out.println(check(model, client));
        }
    }

    /** Una riga di esito per un modello. */
    public static String check(String model, ToolLlm llm) {
        Tool time = Tool.of("current_time", "Restituisce l'ora attuale. Chiamalo ogni volta che serve sapere che ore sono.",
                JsonSchema.object().build(), a -> Map.of("ora", LocalTime.now().withNano(0).toString()));
        ArrayNode messages = new ObjectMapper().createArrayNode();
        messages.addObject().put("role", "user").put("content", "Che ore sono? Usa lo strumento current_time.");
        try {
            Turn turn = llm.chat(messages, List.of(time), null);
            if (turn.wantsTools()) {
                return model + ": SUPPORTA il tool calling (ha chiesto " + turn.toolCalls().get(0).name()
                        + " con argomenti " + turn.toolCalls().get(0).arguments() + ")";
            }
            return model + ": accetta il campo tools ma ha risposto con testo senza chiamare lo strumento: "
                    + "supporto debole o prompt ignorato (" + abbreviate(turn.content()) + ")";
        } catch (ToolsNotSupportedException e) {
            return model + ": NON supporta il tool calling (il servizio lo dichiara). Usa le modalità ReAct o azioni JSON.";
        } catch (LlmException e) {
            return model + ": prova non riuscita: " + e.getMessage();
        }
    }

    private static String abbreviate(String s) {
        String flat = s.replaceAll("\\s+", " ").strip();
        return flat.length() <= 80 ? flat : flat.substring(0, 80) + "...";
    }
}
