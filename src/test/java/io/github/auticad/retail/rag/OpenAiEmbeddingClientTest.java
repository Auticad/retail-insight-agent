package io.github.auticad.retail.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Il client degli embedding contro un server HTTP locale che imita /v1/embeddings: nessun modello, nessuna rete. */
class OpenAiEmbeddingClientTest {

    private record Reply(int status, String body) {
    }

    private final ObjectMapper mapper = new ObjectMapper();
    private final Deque<Reply> replies = new ArrayDeque<>();
    private final List<String> bodies = new ArrayList<>();
    private final List<String> paths = new ArrayList<>();
    private final List<Long> pauses = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            synchronized (bodies) {
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                paths.add(exchange.getRequestURI().getPath());
            }
            Reply r = replies.size() > 1 ? replies.removeFirst() : replies.peekFirst();
            byte[] out = r.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(r.status(), out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private OpenAiEmbeddingClient client(int dimensions) {
        return new OpenAiEmbeddingClient(base() + "/", "chiave-segreta", "nomic-embed-text", dimensions,
                "search_document: ", "search_query: ", Duration.ofSeconds(5), pauses::add);
    }

    private static String vectors(double[]... rows) {
        StringBuilder sb = new StringBuilder("{\"data\":[");
        for (int i = 0; i < rows.length; i++) {
            sb.append(i > 0 ? "," : "").append("{\"index\":").append(i).append(",\"embedding\":[");
            for (int j = 0; j < rows[i].length; j++) {
                sb.append(j > 0 ? "," : "").append(rows[i][j]);
            }
            sb.append("]}");
        }
        return sb.append("]}").toString();
    }

    @Test
    void documentsAndQuestionsGetTheirOwnPrefixAndTheVectorIsNormalized() throws Exception {
        replies.add(new Reply(200, vectors(new double[]{3, 4})));
        float[] v = client(2).embedDocument("sconto dipendenti");
        assertEquals(0.6f, v[0], 1e-6);
        assertEquals(0.8f, v[1], 1e-6);
        client(2).embedQuery("quanto è lo sconto");
        JsonNode first = mapper.readTree(bodies.get(0));
        assertEquals("nomic-embed-text", first.path("model").asText());
        assertEquals("search_document: sconto dipendenti", first.path("input").get(0).asText());
        assertEquals("search_query: quanto è lo sconto", mapper.readTree(bodies.get(1)).path("input").get(0).asText());
        assertEquals("/v1/embeddings", paths.get(0));
    }

    @Test
    void manyDocumentsGoInBatchesAndKeepTheirOrder() {
        replies.add(new Reply(200, vectors(new double[]{1, 0}, new double[]{0, 1})));
        List<float[]> out = client(2).embedDocuments(List.of("uno", "due"));
        assertEquals(2, out.size());
        assertEquals(1f, out.get(0)[0], 1e-6);
        assertEquals(1f, out.get(1)[1], 1e-6);
        assertEquals(1, bodies.size(), "due testi stanno in una sola richiesta");
    }

    @Test
    void theResponseIsReorderedByItsIndexField() {
        replies.add(new Reply(200, "{\"data\":[{\"index\":1,\"embedding\":[0,1]},{\"index\":0,\"embedding\":[1,0]}]}"));
        List<float[]> out = client(2).embedDocuments(List.of("uno", "due"));
        assertEquals(1f, out.get(0)[0], 1e-6);
        assertEquals(1f, out.get(1)[1], 1e-6);
    }

    @Test
    void wrongDimensionsAreRefusedWithTheFixInTheMessage() {
        replies.add(new Reply(200, vectors(new double[]{1, 0, 0})));
        LlmException e = assertThrows(LlmException.class, () -> client(768).embedQuery("x"));
        assertTrue(e.getMessage().contains("3 componenti"));
        assertTrue(e.getMessage().contains("EMBED_DIM"));
    }

    @Test
    void aMissingModelExplainsHowToDownloadIt() {
        replies.add(new Reply(404, "{\"error\":{\"message\":\"model not found\"}}"));
        LlmException e = assertThrows(LlmException.class, () -> client(2).embedQuery("x"));
        assertTrue(e.getMessage().contains("ollama pull nomic-embed-text"));
        assertTrue(pauses.isEmpty(), "un 404 non migliora ripetendo");
    }

    @Test
    void aTemporaryServerErrorIsRetried() {
        replies.add(new Reply(503, "{}"));
        replies.add(new Reply(200, vectors(new double[]{1, 0})));
        float[] v = client(2).embedQuery("x");
        assertEquals(1f, v[0], 1e-6);
        assertEquals(List.of(1_000L), pauses);
    }

    @Test
    void theApiKeyNeverAppearsInDescriptions() {
        OpenAiEmbeddingClient c = client(2);
        assertFalse(c.toString().contains("chiave-segreta"));
        assertTrue(c.isLocal());
        assertEquals("nomic-embed-text", c.model());
        assertEquals(2, c.dimensions());
    }

    @Test
    void emptyTextsAreRefusedBeforeAnyRequest() {
        assertThrows(IllegalArgumentException.class, () -> client(2).embedDocument("  "));
        assertTrue(bodies.isEmpty());
    }

    @Test
    void settingsComeFromTheEnvironmentWithLocalDefaults() {
        OpenAiEmbeddingClient defaults = OpenAiEmbeddingClient.fromEnv(k -> null);
        assertEquals("nomic-embed-text", defaults.model());
        assertEquals(768, defaults.dimensions());
        assertTrue(defaults.isLocal());
        OpenAiEmbeddingClient custom = OpenAiEmbeddingClient.fromEnv(Map.of(
                "EMBED_BASE_URL", "https://api.esempio.com/v1", "EMBED_MODEL", "text-embedding-3-small", "EMBED_DIM", "1536")::get);
        assertEquals(1536, custom.dimensions());
        assertFalse(custom.isLocal());
        assertThrows(IllegalArgumentException.class, () -> OpenAiEmbeddingClient.fromEnv(Map.of("EMBED_DIM", "tanti")::get));
    }

    @Test
    void onlyNomicModelsGetPrefixes() {
        assertEquals("search_document: ", OpenAiEmbeddingClient.prefixFor("nomic-embed-text:latest", true));
        assertEquals("search_query: ", OpenAiEmbeddingClient.prefixFor("nomic-embed-text", false));
        assertEquals("", OpenAiEmbeddingClient.prefixFor("mxbai-embed-large", true));
    }
}
