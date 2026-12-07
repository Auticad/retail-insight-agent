package io.github.auticad.retail.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Raccoglie i passi di una richiesta e li inoltra a chi vuole seguirli in diretta (console, file di traccia). */
final class Trace {

    private static final int DETAIL_CHARS = 200;

    private final List<AgentStep> steps = new ArrayList<>();
    private final Consumer<AgentStep> listener;

    Trace(Consumer<AgentStep> listener) {
        this.listener = listener == null ? s -> { } : listener;
    }

    void add(int number, String kind, String name, String detail) {
        AgentStep step = new AgentStep(number, kind, name, detail);
        steps.add(step);
        listener.accept(step);
    }

    List<AgentStep> list() {
        return List.copyOf(steps);
    }

    /** Su una riga e al massimo 200 caratteri: la traccia deve restare leggibile. */
    static String abbreviate(String s) {
        String flat = s.replaceAll("\\s+", " ").strip();
        return flat.length() <= DETAIL_CHARS ? flat : flat.substring(0, DETAIL_CHARS) + "...";
    }
}
