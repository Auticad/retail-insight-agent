package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

/**
 * Modello finto con strumenti: restituisce i giri previsti dal test e registra che cosa gli è stato chiesto.
 * È il modo di provare tutta la logica dell'agente senza rete e senza un modello vero (che sbaglierebbe in modo diverso a ogni prova).
 */
public class FakeToolLlm implements ToolLlm {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Deque<Function<ArrayNode, Turn>> script = new ArrayDeque<>();
    public final List<ArrayNode> requests = new ArrayList<>();
    public final List<List<String>> stops = new ArrayList<>();
    public final List<List<String>> offeredTools = new ArrayList<>();

    /** Il prossimo giro è una risposta di testo. */
    public FakeToolLlm text(String content) {
        script.add(m -> turn(content, List.of(), "stop"));
        return this;
    }

    /** Il prossimo giro chiede uno strumento. */
    public FakeToolLlm call(String id, String name, String arguments) {
        script.add(m -> turn("", List.of(new ToolCall(id, name, arguments)), "tool_calls"));
        return this;
    }

    public FakeToolLlm calls(ToolCall... calls) {
        script.add(m -> turn("", List.of(calls), "tool_calls"));
        return this;
    }

    /** Il prossimo giro è deciso da una funzione che vede la cronologia: per testi che dipendono dai risultati. */
    public FakeToolLlm then(Function<ArrayNode, Turn> reply) {
        script.add(reply);
        return this;
    }

    public FakeToolLlm truncatedText(String content) {
        script.add(m -> turn(content, List.of(), "length"));
        return this;
    }

    public static Turn turn(String content, List<ToolCall> calls, String finish) {
        ObjectNode message = MAPPER.createObjectNode().put("role", "assistant").put("content", content);
        if (!calls.isEmpty()) {
            ArrayNode array = message.putArray("tool_calls");
            for (ToolCall c : calls) {
                ObjectNode n = array.addObject();
                n.put("id", c.id()).put("type", "function");
                n.putObject("function").put("name", c.name()).put("arguments", c.arguments());
            }
        }
        return new Turn(message, content, calls, finish, 100, 20);
    }

    public int calls() {
        return requests.size();
    }

    /** Il testo dell'ultimo messaggio dell'ultima richiesta. */
    public String lastMessage() {
        ArrayNode last = requests.get(requests.size() - 1);
        return last.get(last.size() - 1).path("content").asText();
    }

    @Override
    public Turn chat(ArrayNode messages, List<Tool> tools, List<String> stop) {
        requests.add(messages.deepCopy());
        stops.add(stop == null ? List.of() : List.copyOf(stop));
        offeredTools.add(tools == null ? List.of() : tools.stream().map(Tool::name).toList());
        if (script.isEmpty()) {
            throw new AssertionError("chiamata non prevista al modello");
        }
        return script.removeFirst().apply(messages);
    }

    @Override
    public String describe() {
        return "modello finto con strumenti";
    }
}
