package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sun.net.httpserver.HttpServer;
import io.github.auticad.retail.ai.LlmException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Il client con strumenti contro un server HTTP locale che imita le risposte di Ollama: nessun modello, nessuna rete. */
class ToolChatClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String TOOL_CALL_REPLY = """
            {"choices":[{"index":0,"finish_reason":"tool_calls","message":{"role":"assistant","content":"",
              "tool_calls":[{"id":"call_ab12","type":"function","function":{"name":"month_over_month","arguments":"{\\"month\\":\\"2026-11\\"}"}}]}}],
             "usage":{"prompt_tokens":210,"completion_tokens":25}}""";

    private static final String TEXT_REPLY = """
            {"choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"Monza -10,61%."}}],
             "usage":{"prompt_tokens":300,"completion_tokens":12}}""";

    private record Answer(int status, String body) {
    }

    private final Deque<Answer> answers = new ArrayDeque<>();
    private final List<String> bodies = new ArrayList<>();
    private final List<Long> pauses = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            synchronized (bodies) {
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }
            Answer a = answers.size() > 1 ? answers.removeFirst() : answers.peekFirst();
            byte[] out = a.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(a.status(), out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private ToolChatClient client() {
        return new ToolChatClient("http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "ollama", "llama3.2",
                0.1, Duration.ofSeconds(5), pauses::add);
    }

    private ArrayNode question() {
        ArrayNode messages = JSON.createArrayNode();
        messages.addObject().put("role", "user").put("content", "ciao");
        return messages;
    }

    @Test
    void parsesAToolCallAndKeepsTheAssistantMessageForTheHistory() {
        answers.add(new Answer(200, TOOL_CALL_REPLY));
        Turn t = client().chat(question(), List.of(), null);
        assertTrue(t.wantsTools());
        assertEquals("tool_calls", t.finishReason());
        ToolCall call = t.toolCalls().get(0);
        assertEquals("call_ab12", call.id());
        assertEquals("month_over_month", call.name());
        assertEquals("{\"month\":\"2026-11\"}", call.arguments());        // gli argomenti restano una stringa
        assertEquals("assistant", t.assistantMessage().path("role").asText());
        assertEquals("call_ab12", t.assistantMessage().path("tool_calls").get(0).path("id").asText());
        assertEquals(210, t.inputTokens());
        assertEquals(25, t.outputTokens());
    }

    @Test
    void argumentsAlreadyAnObjectAreNormalisedToAString() {
        answers.add(new Answer(200, """
                {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,
                  "tool_calls":[{"id":"x","function":{"name":"list_stores","arguments":{"a":1}}}]}}]}"""));
        Turn t = client().chat(question(), null, null);
        assertEquals("{\"a\":1}", t.toolCalls().get(0).arguments());
        assertEquals("", t.assistantMessage().path("content").asText("?"), "content null diventa stringa vuota");
    }

    @Test
    void parsesAPlainTextAnswer() {
        answers.add(new Answer(200, TEXT_REPLY));
        Turn t = client().chat(question(), null, null);
        assertFalse(t.wantsTools());
        assertEquals("Monza -10,61%.", t.content());
        assertFalse(t.truncated());
    }

    @Test
    void sendsToolsAndStopSequencesInTheRequest() throws Exception {
        answers.add(new Answer(200, TEXT_REPLY));
        List<Tool> tools = new RetailTools(new FakeRetailData()).all();
        client().chat(question(), tools, List.of("Observation:"));
        JsonNode body = JSON.readTree(bodies.get(0));
        assertEquals("llama3.2", body.path("model").asText());
        assertEquals(tools.size(), body.path("tools").size());
        JsonNode first = body.path("tools").get(0);
        assertEquals("function", first.path("type").asText());
        assertEquals("list_stores", first.path("function").path("name").asText());
        assertEquals("object", first.path("function").path("parameters").path("type").asText());
        assertEquals("Observation:", body.path("stop").get(0).asText());
    }

    @Test
    void withoutToolsTheRequestHasNoToolsField() throws Exception {
        answers.add(new Answer(200, TEXT_REPLY));
        client().chat(question(), List.of(), null);
        JsonNode body = JSON.readTree(bodies.get(0));
        assertTrue(body.path("tools").isMissingNode());
        assertTrue(body.path("stop").isMissingNode());
    }

    @Test
    void aModelWithoutToolSupportGivesAClearError() {
        answers.add(new Answer(400, "{\"error\":{\"message\":\"registry.ollama.ai/library/gemma3:1b does not support tools\"}}"));
        ToolsNotSupportedException e = assertThrows(ToolsNotSupportedException.class,
                () -> client().chat(question(), new RetailTools(new FakeRetailData()).all(), null));
        assertTrue(e.getMessage().contains("llama3.2"), e.getMessage());
        assertTrue(e.getMessage().contains("ReAct"), e.getMessage());
        assertFalse(e.retryable());
        assertEquals(1, bodies.size(), "non si riprova: la causa è il modello");
    }

    @Test
    void anotherBadRequestIsAPlainErrorWithoutRetry() {
        answers.add(new Answer(400, "{\"error\":\"invalid\"}"));
        LlmException e = assertThrows(LlmException.class, () -> client().chat(question(), null, null));
        assertFalse(e instanceof ToolsNotSupportedException);
        assertEquals(400, e.status());
        assertEquals(1, bodies.size());
    }

    @Test
    void retriesTemporaryServerErrors() {
        answers.add(new Answer(503, "occupato"));
        answers.add(new Answer(200, TEXT_REPLY));
        Turn t = client().chat(question(), null, null);
        assertEquals("Monza -10,61%.", t.content());
        assertEquals(2, bodies.size());
        assertEquals(List.of(1_000L), pauses);
    }

    @Test
    void aTruncatedAnswerIsReported() {
        answers.add(new Answer(200, TEXT_REPLY.replace("\"stop\"", "\"length\"")));
        assertTrue(client().chat(question(), null, null).truncated());
    }

    @Test
    void nonJsonAndMissingMessageAreErrors() {
        answers.add(new Answer(200, "<html>"));
        assertThrows(LlmException.class, () -> client().chat(question(), null, null));
        answers.clear();
        answers.add(new Answer(200, "{\"choices\":[]}"));
        LlmException e = assertThrows(LlmException.class, () -> client().chat(question(), null, null));
        assertTrue(e.getMessage().contains("choices[0].message"), e.getMessage());
    }

    @Test
    void describeNeverShowsTheKey() {
        String d = client().describe();
        assertTrue(d.startsWith("llama3.2 (http://127.0.0.1:"), d);
        assertFalse(d.contains("ollama") && d.contains("Bearer"));
    }

    @Test
    void anInvalidBaseUrlIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ToolChatClient("localhost:11434", "k", "m", 0));
    }

    @Test
    void fromEnvUsesTheSameVariablesAsTheSimpleClient() {
        ToolChatClient c = ToolChatClient.fromEnv(name -> name.equals("LLM_MODEL") ? "llama3.2:latest" : null, 0.1);
        assertTrue(c.describe().startsWith("llama3.2:latest (http://localhost:11434/v1"), c.describe());
    }
}
