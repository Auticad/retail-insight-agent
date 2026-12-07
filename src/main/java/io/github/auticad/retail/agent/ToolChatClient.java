package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.auticad.retail.ai.LlmException;
import io.github.auticad.retail.ai.OpenAiCompatibleClient;
import io.github.auticad.retail.util.Retry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Client OpenAI-compatible con supporto agli strumenti ({@code tools}, {@code tool_calls}, messaggi {@code tool}).
 *
 * Parallelo di {@link OpenAiCompatibleClient}, che resta il client per le chiamate «semplici» (commento ai KPI,
 * recensioni): quel client lavora con messaggi di solo testo, qui i messaggi sono JSON perché un messaggio
 * dell'assistente può contenere {@code tool_calls} e un messaggio {@code tool} deve portare {@code tool_call_id}.
 */
public final class ToolChatClient implements ToolLlm {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);
    private static final int MAX_ATTEMPTS = 3;
    private static final long FIRST_DELAY_MS = 1_000;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final URI endpoint;
    private final String apiKey;
    private final String model;
    private final double temperature;
    private final Duration timeout;
    private final Retry.Sleeper sleeper;

    public ToolChatClient(String baseUrl, String apiKey, String model, double temperature) {
        this(baseUrl, apiKey, model, temperature, REQUEST_TIMEOUT, Thread::sleep);
    }

    /** Costruttore completo: nei test il tempo limite è breve e l'attesa tra i tentativi è finta. */
    ToolChatClient(String baseUrl, String apiKey, String model, double temperature, Duration timeout, Retry.Sleeper sleeper) {
        this.endpoint = URI.create(Objects.requireNonNull(baseUrl, "indirizzo obbligatorio").strip()
                .replaceAll("/+$", "") + "/chat/completions");
        if (endpoint.getHost() == null) {
            throw new IllegalArgumentException("LLM_BASE_URL non valido: " + baseUrl);
        }
        this.apiKey = Objects.requireNonNull(apiKey, "chiave obbligatoria");
        this.model = Objects.requireNonNull(model, "modello obbligatorio");
        this.temperature = temperature;
        this.timeout = timeout;
        this.sleeper = sleeper;
    }

    /** Stesse variabili d'ambiente del client semplice: LLM_BASE_URL, LLM_API_KEY, LLM_MODEL. */
    public static ToolChatClient fromEnv(double temperature) {
        return fromEnv(System::getenv, temperature);
    }

    public static ToolChatClient fromEnv(Function<String, String> env, double temperature) {
        return new ToolChatClient(
                valueOrDefault(env.apply("LLM_BASE_URL"), OpenAiCompatibleClient.DEFAULT_BASE_URL),
                valueOrDefault(env.apply("LLM_API_KEY"), OpenAiCompatibleClient.DEFAULT_API_KEY),
                valueOrDefault(env.apply("LLM_MODEL"), OpenAiCompatibleClient.DEFAULT_MODEL),
                temperature);
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    @Override
    public Turn chat(ArrayNode messages, List<Tool> tools, List<String> stop) {
        String body = requestBody(messages, tools, stop);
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

    String requestBody(ArrayNode messages, List<Tool> tools, List<String> stop) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.put("temperature", temperature);
        root.set("messages", messages);
        if (tools != null && !tools.isEmpty()) {
            ArrayNode array = root.putArray("tools");
            for (Tool t : tools) {
                ObjectNode fn = array.addObject().put("type", "function").putObject("function");
                fn.put("name", t.name());
                fn.put("description", t.description());
                fn.set("parameters", t.parameters());
            }
        }
        if (stop != null && !stop.isEmpty()) {
            ArrayNode array = root.putArray("stop");
            stop.forEach(array::add);
        }
        return root.toString();
    }

    private Turn send(String body) {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(timeout)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            throw new LlmException("nessuna risposta entro " + timeout.toSeconds()
                    + " secondi: prova un modello più piccolo", LlmException.NOT_RETRYABLE, e);
        } catch (IOException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new LlmException("errore di rete verso " + describe() + ": " + why + " (il servizio è acceso?)",
                    LlmException.NETWORK, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("chiamata interrotta", LlmException.NOT_RETRYABLE, e);
        }
        if (response.statusCode() != 200) {
            throw httpError(response.statusCode(), response.body());
        }
        return parse(response.body());
    }

    private LlmException httpError(int status, String body) {
        // Ollama risponde 400 «... does not support tools» ai modelli senza tool calling (per esempio gemma3)
        if (status == 400 && body != null && body.contains("does not support tools")) {
            return new ToolsNotSupportedException(model, "il servizio risponde: does not support tools");
        }
        String hint = switch (status) {
            case 401, 403 -> "chiave API non valida o mancante";
            case 404 -> "modello o endpoint inesistente (controlla LLM_MODEL e LLM_BASE_URL)";
            case 429 -> "limite di richieste superato";
            default -> "errore del servizio";
        };
        return new LlmException("HTTP " + status + " - " + hint + ": " + abbreviate(body), status, null);
    }

    private Turn parse(String body) {
        JsonNode json;
        try {
            json = mapper.readTree(body);
        } catch (IOException e) {
            throw new LlmException("risposta non JSON: " + abbreviate(body), LlmException.NOT_RETRYABLE, e);
        }
        JsonNode choice = json.path("choices").path(0);
        JsonNode message = choice.path("message");
        if (!message.isObject()) {
            throw new LlmException("risposta senza choices[0].message: " + abbreviate(body), LlmException.NOT_RETRYABLE, null);
        }
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode c : message.path("tool_calls")) {
            JsonNode fn = c.path("function");
            JsonNode args = fn.path("arguments");
            // alcuni servizi restituiscono gli argomenti già come oggetto: lo riportiamo alla forma standard (stringa)
            String argText = args.isTextual() ? args.asText() : args.isMissingNode() ? "{}" : args.toString();
            calls.add(new ToolCall(c.path("id").asText(""), fn.path("name").asText(""), argText));
        }
        ObjectNode assistant = ((ObjectNode) message).deepCopy();
        assistant.put("role", "assistant");
        if (assistant.path("content").isNull()) {
            assistant.put("content", "");                   // null è ammesso dal protocollo ma non da tutti i server
        }
        return new Turn(assistant, message.path("content").asText(""), calls, choice.path("finish_reason").asText(""),
                json.path("usage").path("prompt_tokens").asInt(), json.path("usage").path("completion_tokens").asInt());
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }

    @Override
    public String describe() {
        String port = endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort();
        return model + " (" + endpoint.getScheme() + "://" + endpoint.getHost() + port + endpoint.getPath() + ")";
    }
}
