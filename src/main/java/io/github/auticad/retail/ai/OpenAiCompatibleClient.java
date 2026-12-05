package io.github.auticad.retail.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.auticad.retail.util.Retry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Client per l'API OpenAI-compatible ({@code POST .../chat/completions}): la espone Ollama in locale
 * e la supportano quasi tutti i servizi in cloud. Cambiare modello o fornitore significa cambiare
 * le variabili LLM_BASE_URL, LLM_API_KEY e LLM_MODEL, non il codice.
 *
 * L'API è senza stato: ogni chiamata porta con sé tutti i messaggi che il modello deve conoscere.
 */
public final class OpenAiCompatibleClient implements LlmClient {

    public static final String DEFAULT_BASE_URL = "http://localhost:11434/v1";
    public static final String DEFAULT_API_KEY = "ollama";
    public static final String DEFAULT_MODEL = "llama3.1:8b";

    /** Un modello locale su CPU può impiegare minuti: il limite è largo di proposito. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);
    private static final int MAX_ATTEMPTS = 3;
    private static final long FIRST_DELAY_MS = 1_000;
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final URI endpoint;
    private final String apiKey;
    private final String model;
    private final double temperature;
    private final boolean jsonMode;
    private final Duration timeout;
    private final Retry.Sleeper sleeper;

    public OpenAiCompatibleClient(String baseUrl, String apiKey, String model, double temperature, boolean jsonMode) {
        this(baseUrl, apiKey, model, temperature, jsonMode, REQUEST_TIMEOUT, Thread::sleep);
    }

    /** Costruttore completo: nei test il tempo limite è breve e l'attesa tra i tentativi è finta. */
    OpenAiCompatibleClient(String baseUrl, String apiKey, String model, double temperature, boolean jsonMode,
                           Duration timeout, Retry.Sleeper sleeper) {
        // concatenazione e non URI.resolve, che su "http://host/v1" scarterebbe "/v1"
        this.endpoint = URI.create(Objects.requireNonNull(baseUrl, "indirizzo obbligatorio").strip()
                .replaceAll("/+$", "") + "/chat/completions");
        if (endpoint.getHost() == null) {
            throw new IllegalArgumentException("LLM_BASE_URL non valido: " + baseUrl + " (esempio: " + DEFAULT_BASE_URL + ")");
        }
        this.apiKey = Objects.requireNonNull(apiKey, "chiave obbligatoria");
        this.model = Objects.requireNonNull(model, "modello obbligatorio");
        this.temperature = temperature;
        this.jsonMode = jsonMode;
        this.timeout = timeout;
        this.sleeper = sleeper;
    }

    public static OpenAiCompatibleClient fromEnv(double temperature, boolean jsonMode) {
        return fromEnv(System::getenv, temperature, jsonMode);
    }

    /** Variante con l'ambiente passato dall'esterno, per provare la logica senza toccare quello vero. */
    public static OpenAiCompatibleClient fromEnv(Function<String, String> env, double temperature, boolean jsonMode) {
        return new OpenAiCompatibleClient(
                valueOrDefault(env.apply("LLM_BASE_URL"), DEFAULT_BASE_URL),
                valueOrDefault(env.apply("LLM_API_KEY"), DEFAULT_API_KEY),
                valueOrDefault(env.apply("LLM_MODEL"), DEFAULT_MODEL),
                temperature, jsonMode);
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    @Override
    public Reply chat(List<ChatMessage> messages) {
        String body = requestBody(messages);
        try {
            return Retry.retry(() -> send(body), MAX_ATTEMPTS, FIRST_DELAY_MS,
                    e -> e instanceof LlmException l && l.retryable(), sleeper);
        } catch (LlmException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("attesa interrotta", LlmException.NOT_RETRYABLE, e);
        } catch (Exception e) {
            throw new LlmException("chiamata al modello non riuscita: " + e, LlmException.NOT_RETRYABLE, e);
        }
    }

    String requestBody(List<ChatMessage> messages) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.put("temperature", temperature);
        if (jsonMode) {
            root.putObject("response_format").put("type", "json_object");
        }
        ArrayNode array = root.putArray("messages");
        for (ChatMessage m : messages) {
            array.addObject().put("role", m.role()).put("content", m.content());
        }
        return root.toString();
    }

    private Reply send(String body) {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(timeout)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        long start = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpConnectTimeoutException e) {
            throw new LlmException("connessione non riuscita verso " + describeEndpoint()
                    + " (il servizio è acceso?)", LlmException.NETWORK, e);
        } catch (HttpTimeoutException e) {
            // ripetere significherebbe aspettare altre due volte lo stesso tempo: meglio dirlo subito
            throw new LlmException("nessuna risposta entro " + timeout.toSeconds()
                    + " secondi: prova un modello più piccolo (per esempio llama3.2:3b)", LlmException.NOT_RETRYABLE, e);
        } catch (IOException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new LlmException("errore di rete verso " + describeEndpoint() + ": " + why
                    + " (il servizio è acceso?)", LlmException.NETWORK, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("chiamata interrotta", LlmException.NOT_RETRYABLE, e);
        }
        long millis = (System.nanoTime() - start) / 1_000_000;
        if (response.statusCode() != 200) {
            String hint = switch (response.statusCode()) {
                case 401, 403 -> "chiave API non valida o mancante";
                case 404 -> "modello o endpoint inesistente (controlla LLM_MODEL e LLM_BASE_URL)";
                case 429 -> "limite di richieste superato";
                default -> "errore del servizio";
            };
            throw new LlmException("HTTP " + response.statusCode() + " - " + hint + ": " + abbreviate(response.body()),
                    response.statusCode(), null);
        }
        return parse(response.body(), millis);
    }

    private Reply parse(String body, long millis) {
        JsonNode json;
        try {
            json = mapper.readTree(body);
        } catch (IOException e) {
            throw new LlmException("risposta non JSON: " + abbreviate(body), LlmException.NOT_RETRYABLE, e);
        }
        JsonNode choice = json.path("choices").path(0);
        JsonNode content = choice.path("message").path("content");
        if (!content.isTextual()) {
            // un 200 senza testo non è una risposta vuota: è un formato che il client non capisce
            throw new LlmException("risposta senza choices[0].message.content: " + abbreviate(body),
                    LlmException.NOT_RETRYABLE, null);
        }
        return new Reply(content.asText(),
                choice.path("finish_reason").asText(""),
                json.path("usage").path("prompt_tokens").asInt(),
                json.path("usage").path("completion_tokens").asInt(),
                millis);
    }

    private static String abbreviate(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }

    /** Solo schema, host, porta e percorso: eventuali credenziali o parametri nell'indirizzo non si stampano. */
    private String describeEndpoint() {
        String port = endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort();
        return endpoint.getScheme() + "://" + endpoint.getHost() + port + endpoint.getPath();
    }

    @Override
    public String describe() {
        return model + " (" + describeEndpoint() + ")";
    }

    @Override
    public boolean isLocal() {
        return LOCAL_HOSTS.contains(endpoint.getHost());
    }

    @Override
    public String toString() {
        return "OpenAiCompatibleClient[" + describe() + "]";            // mai la chiave
    }
}
