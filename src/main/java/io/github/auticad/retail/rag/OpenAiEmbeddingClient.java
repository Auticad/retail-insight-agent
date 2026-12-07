package io.github.auticad.retail.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.util.Retry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Embedding tramite l'API OpenAI-compatible {@code POST .../embeddings}, esposta da Ollama in locale.
 *
 * Variabili: EMBED_BASE_URL (predefinita Ollama locale), EMBED_API_KEY, EMBED_MODEL (nomic-embed-text), EMBED_DIM (768).
 * Sono separate da LLM_*: il modello di testo può stare in cloud mentre i documenti restano in locale.
 */
public final class OpenAiEmbeddingClient implements EmbeddingClient {

    public static final String DEFAULT_BASE_URL = "http://localhost:11434/v1";
    public static final String DEFAULT_API_KEY = "ollama";
    public static final String DEFAULT_MODEL = "nomic-embed-text";
    public static final int DEFAULT_DIMENSIONS = 768;

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);
    private static final int MAX_ATTEMPTS = 3;
    private static final long FIRST_DELAY_MS = 1_000;
    private static final int BATCH = 16;
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final URI endpoint;
    private final String apiKey;
    private final String model;
    private final int dimensions;
    private final String documentPrefix;
    private final String queryPrefix;
    private final Duration timeout;
    private final Retry.Sleeper sleeper;

    public OpenAiEmbeddingClient(String baseUrl, String apiKey, String model, int dimensions) {
        this(baseUrl, apiKey, model, dimensions, prefixFor(model, true), prefixFor(model, false), REQUEST_TIMEOUT, Thread::sleep);
    }

    OpenAiEmbeddingClient(String baseUrl, String apiKey, String model, int dimensions,
                          String documentPrefix, String queryPrefix, Duration timeout, Retry.Sleeper sleeper) {
        this.endpoint = URI.create(Objects.requireNonNull(baseUrl, "indirizzo obbligatorio").strip()
                .replaceAll("/+$", "") + "/embeddings");
        if (endpoint.getHost() == null) {
            throw new IllegalArgumentException("EMBED_BASE_URL non valido: " + baseUrl + " (esempio: " + DEFAULT_BASE_URL + ")");
        }
        if (dimensions < 1) {
            throw new IllegalArgumentException("EMBED_DIM deve essere positivo: " + dimensions);
        }
        this.apiKey = Objects.requireNonNull(apiKey, "chiave obbligatoria");
        this.model = Objects.requireNonNull(model, "modello obbligatorio");
        this.dimensions = dimensions;
        this.documentPrefix = documentPrefix;
        this.queryPrefix = queryPrefix;
        this.timeout = timeout;
        this.sleeper = sleeper;
    }

    public static OpenAiEmbeddingClient fromEnv() {
        return fromEnv(System::getenv);
    }

    public static OpenAiEmbeddingClient fromEnv(Function<String, String> env) {
        String dim = valueOrDefault(env.apply("EMBED_DIM"), String.valueOf(DEFAULT_DIMENSIONS));
        int dimensions;
        try {
            dimensions = Integer.parseInt(dim.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("EMBED_DIM non è un numero intero: " + dim);
        }
        return new OpenAiEmbeddingClient(
                valueOrDefault(env.apply("EMBED_BASE_URL"), DEFAULT_BASE_URL),
                valueOrDefault(env.apply("EMBED_API_KEY"), DEFAULT_API_KEY),
                valueOrDefault(env.apply("EMBED_MODEL"), DEFAULT_MODEL),
                dimensions);
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    /** nomic-embed-text è addestrato con due prefissi: uno per i documenti da conservare, uno per le domande. */
    static String prefixFor(String model, boolean document) {
        if (model.startsWith("nomic-embed-text")) {
            return document ? "search_document: " : "search_query: ";
        }
        return "";
    }

    @Override
    public float[] embedDocument(String text) {
        requireText(text);
        return embedAll(List.of(documentPrefix + text)).get(0);
    }

    @Override
    public float[] embedQuery(String text) {
        requireText(text);
        return embedAll(List.of(queryPrefix + text)).get(0);
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        texts.forEach(OpenAiEmbeddingClient::requireText);
        List<float[]> out = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += BATCH) {
            List<String> batch = texts.subList(from, Math.min(texts.size(), from + BATCH)).stream()
                    .map(t -> documentPrefix + t).toList();
            out.addAll(embedAll(batch));
        }
        return out;
    }

    /** Si controlla il testo vero, prima del prefisso: «search_query: » da solo non è vuoto ma non dice niente. */
    private static void requireText(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("non si può calcolare l'embedding di un testo vuoto");
        }
    }

    private List<float[]> embedAll(List<String> inputs) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        ArrayNode array = root.putArray("input");
        inputs.forEach(array::add);
        String body = root.toString();
        try {
            return Retry.retry(() -> send(body, inputs.size()), MAX_ATTEMPTS, FIRST_DELAY_MS,
                    e -> e instanceof LlmException l && l.retryable(), sleeper);
        } catch (LlmException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("attesa interrotta", LlmException.NOT_RETRYABLE, e);
        } catch (Exception e) {
            throw new LlmException("chiamata al modello di embedding non riuscita: " + e, LlmException.NOT_RETRYABLE, e);
        }
    }

    private List<float[]> send(String body, int expected) {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(timeout)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpConnectTimeoutException e) {
            throw new LlmException("connessione non riuscita verso " + describeEndpoint() + " (il servizio è acceso?)",
                    LlmException.NETWORK, e);
        } catch (HttpTimeoutException e) {
            throw new LlmException("nessuna risposta entro " + timeout.toSeconds() + " secondi dal modello di embedding",
                    LlmException.NOT_RETRYABLE, e);
        } catch (IOException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new LlmException("errore di rete verso " + describeEndpoint() + ": " + why + " (il servizio è acceso?)",
                    LlmException.NETWORK, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("chiamata interrotta", LlmException.NOT_RETRYABLE, e);
        }
        if (response.statusCode() != 200) {
            String hint = switch (response.statusCode()) {
                case 401, 403 -> "chiave API non valida o mancante";
                case 404 -> "modello o endpoint inesistente: il modello va scaricato con «ollama pull " + model + "»";
                case 429 -> "limite di richieste superato";
                default -> "errore del servizio";
            };
            throw new LlmException("HTTP " + response.statusCode() + " - " + hint + ": " + abbreviate(response.body()),
                    response.statusCode(), null);
        }
        return parse(response.body(), expected);
    }

    private List<float[]> parse(String body, int expected) {
        JsonNode data;
        try {
            data = mapper.readTree(body).path("data");
        } catch (IOException e) {
            throw new LlmException("risposta non JSON: " + abbreviate(body), LlmException.NOT_RETRYABLE, e);
        }
        if (!data.isArray() || data.size() != expected) {
            throw new LlmException("attesi " + expected + " vettori, risposta: " + abbreviate(body), LlmException.NOT_RETRYABLE, null);
        }
        float[][] out = new float[expected][];
        for (int i = 0; i < data.size(); i++) {
            JsonNode item = data.get(i);
            int position = item.path("index").asInt(i);          // l'ordine della risposta è quello dato da index
            JsonNode values = item.path("embedding");
            if (position < 0 || position >= expected || !values.isArray()) {
                throw new LlmException("vettore non valido nella risposta: " + abbreviate(item.toString()), LlmException.NOT_RETRYABLE, null);
            }
            if (values.size() != dimensions) {
                throw new LlmException("il modello " + model + " restituisce vettori di " + values.size()
                        + " componenti ma EMBED_DIM è " + dimensions + ": allinea EMBED_DIM e la colonna vector(N) del database",
                        LlmException.NOT_RETRYABLE, null);
            }
            float[] v = new float[values.size()];
            for (int j = 0; j < v.length; j++) {
                v[j] = (float) values.get(j).asDouble();
            }
            out[position] = Vectors.normalize(v);
        }
        return List.of(out);
    }

    private static String abbreviate(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }

    private String describeEndpoint() {
        String port = endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort();
        return endpoint.getScheme() + "://" + endpoint.getHost() + port + endpoint.getPath();
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    @Override
    public boolean isLocal() {
        return LOCAL_HOSTS.contains(endpoint.getHost());
    }

    @Override
    public String toString() {
        return model + " (" + describeEndpoint() + ")";
    }
}
