package io.github.auticad.retail.assistant;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Una domanda dell'insieme di valutazione: la rotta giusta e i fatti che la risposta deve contenere.
 *
 * Riga del file: {@code ID;ROTTA;domanda;fatto1 && fatto2}. Ogni fatto può avere alternative separate da {@code |};
 * la risposta è corretta se ogni fatto compare con almeno una delle sue alternative. Per le domande fuori ambito si scrive «-».
 * Punti e virgole sono ignorati nel confronto: «46.767,23 €» contiene «46767».
 *
 * I valori attesi si scrivono PRIMA di guardare le risposte del modello, e si calcolano con SQL sui dati, non con il modello.
 */
public record EvalQuestion(String id, Route route, String question, List<List<String>> facts) {

    public EvalQuestion {
        facts = facts.stream().map(List::copyOf).toList();
        if (route != Route.OUT_OF_SCOPE && facts.isEmpty()) {
            throw new IllegalArgumentException(id + ": una domanda nell'ambito dell'assistente ha bisogno di almeno un fatto atteso");
        }
    }

    public static List<EvalQuestion> load(Path file) throws IOException {
        List<EvalQuestion> out = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split(";", -1);
            if (parts.length != 4 || parts[2].isBlank() || parts[3].isBlank()) {
                throw new IllegalArgumentException("riga non valida in " + file + " (serve «ID;ROTTA;domanda;fatti»): " + line);
            }
            String id = parts[0].strip();
            if (!ids.add(id)) {
                throw new IllegalArgumentException("identificativo ripetuto in " + file + ": " + id);
            }
            Route route;
            try {
                route = Route.valueOf(parts[1].strip());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("rotta sconosciuta in " + file + " (" + parts[1] + "): usa DATA, POLICY, BOTH o OUT_OF_SCOPE");
            }
            List<List<String>> facts = new ArrayList<>();
            if (!parts[3].strip().equals("-")) {
                for (String fact : parts[3].split("&&")) {
                    facts.add(List.of(fact.strip().split("\\|")).stream().map(String::strip).toList());
                }
            }
            out.add(new EvalQuestion(id, route, parts[2].strip(), facts));
        }
        return out;
    }

    /** Vero se ogni fatto atteso compare nella risposta con almeno una delle sue alternative. */
    public boolean factsPresent(String answer) {
        String a = normalise(answer);
        return facts.stream().allMatch(alternatives -> alternatives.stream().map(EvalQuestion::normalise).anyMatch(a::contains));
    }

    static String normalise(String s) {
        return s.toLowerCase(Locale.ITALY).replace(".", "").replace(",", "");
    }
}
