package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Lettura e validazione degli argomenti scelti dal modello. Gli argomenti sono input esterno come quelli di un utente:
 * il tipo, il formato e l'intervallo si controllano sempre, e il messaggio d'errore dice come correggere.
 */
final class Args {

    private Args() {
    }

    static LocalDate date(JsonNode args, String name) {
        JsonNode v = args.path(name);
        if (!v.isTextual()) {
            throw new IllegalArgumentException("manca il parametro «" + name + "» (data nel formato AAAA-MM-GG)");
        }
        try {
            return LocalDate.parse(v.asText().strip());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("«" + name + "» = \"" + v.asText() + "\" non è una data valida: usa AAAA-MM-GG, per esempio 2026-11-30");
        }
    }

    static YearMonth month(JsonNode args, String name) {
        return optionalMonth(args, name).orElseThrow(() ->
                new IllegalArgumentException("manca il parametro «" + name + "» (mese nel formato AAAA-MM)"));
    }

    static Optional<YearMonth> optionalMonth(JsonNode args, String name) {
        JsonNode v = args.path(name);
        if (v.isMissingNode() || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
            return Optional.empty();
        }
        if (!v.isTextual()) {
            throw new IllegalArgumentException("«" + name + "» deve essere un testo nel formato AAAA-MM");
        }
        try {
            return Optional.of(YearMonth.parse(v.asText().strip()));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("«" + name + "» = \"" + v.asText() + "\" non è un mese valido: usa AAAA-MM, per esempio 2026-11");
        }
    }

    static Optional<String> optionalText(JsonNode args, String name) {
        JsonNode v = args.path(name);
        if (v.isMissingNode() || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
            return Optional.empty();
        }
        if (!v.isTextual()) {
            throw new IllegalArgumentException("«" + name + "» deve essere un testo");
        }
        return Optional.of(v.asText().strip());
    }

    static int integer(JsonNode args, String name, int min, int max, int fallback) {
        JsonNode v = args.path(name);
        if (v.isMissingNode() || v.isNull()) {
            return fallback;
        }
        if (!v.isIntegralNumber()) {
            throw new IllegalArgumentException("«" + name + "» deve essere un numero intero tra " + min + " e " + max);
        }
        int n = v.asInt();
        if (n < min || n > max) {
            throw new IllegalArgumentException("«" + name + "» = " + n + " è fuori intervallo: ammesso da " + min + " a " + max);
        }
        return n;
    }

    static void period(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la data finale " + to + " precede quella iniziale " + from + ": scambiale");
        }
    }
}
