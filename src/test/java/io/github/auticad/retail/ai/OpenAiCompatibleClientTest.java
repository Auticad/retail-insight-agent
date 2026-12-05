package io.github.auticad.retail.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Il client contro un server HTTP locale che imita il formato OpenAI-compatible: nessun modello, nessuna rete. */
class OpenAiCompatibleClientTest {

    private static final String OK = """
            {"choices":[{"index":0,"message":{"role":"assistant","content":"ciao"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":38,"completion_tokens":61,"total_tokens":99}}""";

    private record Answer(int status, String body, long delayMs) {
    }

    private final Deque<Answer> answers = new ArrayDeque<>();
    private final List<String> bodies = new ArrayList<>();
    private final List<String> paths = new ArrayList<>();
    private final List<String> authorizations = new ArrayList<>();
    private final List<Long> pauses = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            synchronized (bodies) {
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                paths.add(exchange.getRequestURI().getPath());
                authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            }
            Answer a = answers.size() > 1 ? answers.removeFirst() : answers.peekFirst();
            try {
                Thread.sleep(a.delayMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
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

    private void respond(int status, String body) {
        answers.add(new Answer(status, body, 0));
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private OpenAiCompatibleClient client(boolean jsonMode, Duration timeout) {
        return new OpenAiCompatibleClient(baseUrl() + "/", "chiave-segreta", "modello-x", 0.2, jsonMode,
                timeout, pauses::add);
    }

    private OpenAiCompatibleClient client(boolean jsonMode) {
        return client(jsonMode, Duration.ofSeconds(5));
    }

    private static List<ChatMessage> question() {
        return List.of(ChatMessage.system("regole"), ChatMessage.user("L'incasso è \"alto\"?\nSecondo $1"));
    }

    @Test
    void sendsTheExpectedRequestAndReadsTheReply() throws Exception {
        respond(200, OK);
        LlmClient.Reply reply = client(true).chat(question());

        assertEquals("ciao", reply.text());
        assertEquals("stop", reply.finishReason());
        assertEquals(38, reply.inputTokens());
        assertEquals(61, reply.outputTokens());
        assertFalse(reply.truncated());
        assertEquals("/v1/chat/completions", paths.get(0));
        assertEquals("Bearer chiave-segreta", authorizations.get(0));
        JsonNode body = new ObjectMapper().readTree(bodies.get(0));
        assertEquals("modello-x", body.path("model").asText());
        assertEquals(0.2, body.path("temperature").asDouble());
        assertEquals("json_object", body.path("response_format").path("type").asText());
        assertEquals("system", body.path("messages").path(0).path("role").asText());
        assertEquals("L'incasso è \"alto\"?\nSecondo $1", body.path("messages").path(1).path("content").asText());
    }

    @Test
    void withoutJsonModeTheFieldIsAbsent() throws Exception {
        respond(200, OK);
        client(false).chat(question());
        assertTrue(new ObjectMapper().readTree(bodies.get(0)).path("response_format").isMissingNode());
    }

    @Test
    void notFoundIsExplainedAndNotRetried() {
        respond(404, "{\"error\":\"model not found\"}");
        LlmException e = assertThrows(LlmException.class, () -> client(false).chat(question()));
        assertEquals(404, e.status());
        assertTrue(e.getMessage().contains("LLM_MODEL"), e.getMessage());
        assertEquals(1, bodies.size());
        assertTrue(pauses.isEmpty());
    }

    @Test
    void serverErrorsAndRateLimitsAreRetriedWithGrowingPauses() {
        respond(503, "occupato");
        respond(429, "piano");
        respond(200, OK);
        assertEquals("ciao", client(false).chat(question()).text());
        assertEquals(3, bodies.size());
        assertEquals(List.of(1_000L, 2_000L), pauses);
    }

    @Test
    void givesUpAfterThreeAttempts() {
        respond(500, "rotto");
        LlmException e = assertThrows(LlmException.class, () -> client(false).chat(question()));
        assertEquals(500, e.status());
        assertEquals(3, bodies.size());
    }

    @Test
    void aSlowModelIsNotAskedAgain() {
        answers.add(new Answer(200, OK, 1_500));
        LlmException e = assertThrows(LlmException.class,
                () -> client(false, Duration.ofMillis(200)).chat(question()));
        assertEquals(LlmException.NOT_RETRYABLE, e.status());
        assertTrue(e.getMessage().contains("nessuna risposta"), e.getMessage());
        assertTrue(pauses.isEmpty());
    }

    @Test
    void aServiceThatIsOffIsRetriedAndReportedReadably() {
        OpenAiCompatibleClient off = new OpenAiCompatibleClient("http://127.0.0.1:1/v1", "k", "m", 0, false,
                Duration.ofSeconds(5), pauses::add);
        LlmException e = assertThrows(LlmException.class, () -> off.chat(question()));
        assertEquals(LlmException.NETWORK, e.status());
        assertTrue(e.getMessage().contains("il servizio è acceso?"), e.getMessage());
        assertFalse(e.getMessage().contains("null"), e.getMessage());
        assertEquals(2, pauses.size());
    }

    @Test
    void unexpectedBodiesAreErrorsNotEmptyAnswers() {
        for (String body : new String[] {"<html>proxy</html>", "{}", "{\"choices\":[]}",
                "{\"choices\":[{\"message\":{\"content\":null}}]}"}) {
            answers.clear();
            respond(200, body);
            LlmException e = assertThrows(LlmException.class, () -> client(false).chat(question()), body);
            assertFalse(e.retryable(), body);
        }
    }

    @Test
    void environmentDefaultsAndOverrides() {
        OpenAiCompatibleClient defaults = OpenAiCompatibleClient.fromEnv(k -> null, 0.1, true);
        assertEquals("llama3.1:8b (http://localhost:11434/v1/chat/completions)", defaults.describe());
        assertTrue(defaults.isLocal());
        Map<String, String> env = Map.of("LLM_BASE_URL", "https://api.example.com/v1",
                "LLM_API_KEY", "sk-segreta", "LLM_MODEL", "grande");
        OpenAiCompatibleClient cloud = OpenAiCompatibleClient.fromEnv(env::get, 0.1, true);
        assertFalse(cloud.isLocal());
        assertFalse(cloud.toString().contains("sk-segreta"));
    }

    @Test
    void anAddressWithoutSchemeIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new OpenAiCompatibleClient("localhost:11434/v1", "k", "m", 0, false));
    }
}
