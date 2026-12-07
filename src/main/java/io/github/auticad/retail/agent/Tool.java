package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Objects;

/**
 * Uno strumento che l'agente può usare: un nome, una descrizione e uno schema dei parametri (ciò che legge il modello)
 * più una funzione Java (ciò che esegue il programma).
 *
 * La funzione riceve gli argomenti già letti come JSON e restituisce un oggetto serializzabile.
 * Se gli argomenti non sono validi lancia {@link IllegalArgumentException} con un messaggio che spiega come correggerli:
 * l'agente lo rimanda al modello, che di solito sa riprovare.
 */
public record Tool(String name, String description, ObjectNode parameters, Function function) {

    @FunctionalInterface
    public interface Function {
        Object apply(JsonNode arguments) throws Exception;
    }

    public Tool {
        Objects.requireNonNull(name, "nome obbligatorio");
        if (!name.matches("[a-z][a-z0-9_]{0,63}")) {
            throw new IllegalArgumentException("nome di strumento non valido (minuscole, cifre e _): " + name);
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("lo strumento " + name + " ha bisogno di una descrizione: è ciò che il modello legge");
        }
        Objects.requireNonNull(parameters, "schema dei parametri obbligatorio");
        Objects.requireNonNull(function, "funzione obbligatoria");
    }

    public static Tool of(String name, String description, ObjectNode parameters, Function function) {
        return new Tool(name, description, parameters, function);
    }

    public Object execute(JsonNode arguments) throws Exception {
        return function.apply(arguments);
    }
}
